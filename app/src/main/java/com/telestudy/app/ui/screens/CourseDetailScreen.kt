package com.telestudy.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.telestudy.app.data.local.entity.CourseEntity
import com.telestudy.app.ui.model.CourseDetailUiState
import com.telestudy.app.ui.model.LessonUiModel
import com.telestudy.app.ui.model.ModuleGroupUiModel
import com.telestudy.app.ui.theme.StudioCard
import com.telestudy.app.ui.theme.StudioIconButton
import com.telestudy.app.ui.theme.StudioProgressBar
import com.telestudy.app.ui.theme.StudioSecondaryButton
import com.telestudy.app.ui.theme.StudioSegmentedRow
import com.telestudy.app.ui.theme.TabularNumericStyle
import com.telestudy.app.ui.theme.TeleStudyTheme
import com.telestudy.app.ui.theme.bounceClick
import java.io.File

@Composable
fun CourseDetailScreen(
    uiState: CourseDetailUiState,
    onBack: () -> Unit,
    onSelectViewMode: (String) -> Unit,
    onToggleModuleExpanded: (String, Boolean) -> Unit,
    onCreateModule: (String) -> Unit,
    onRenameModule: (String, String) -> Unit,
    onMoveLesson: (Long, String) -> Unit,
    onRequestThumbnail: (Int) -> Unit,
    onPlayLesson: (Long) -> Unit
) {
    val palette = TeleStudyTheme.palette
    val context = LocalContext.current

    var showCreateModuleDialog by remember { mutableStateOf(false) }
    var renamingModule by remember { mutableStateOf<String?>(null) }
    var movingLesson by remember { mutableStateOf<LessonUiModel?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        val course = uiState.course

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioIconButton(
                icon = Icons.Rounded.ArrowBackIosNew,
                contentDescription = "Voltar",
                onClick = onBack,
                size = 38.dp,
                iconSize = 18.dp
            )
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceCard)
                    .border(TeleStudyTheme.metrics.hairlineBorder, palette.border, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                val coverFile = course?.coverPath?.let { File(it) }
                if (coverFile != null && coverFile.exists()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(coverFile)
                            .size(128)
                            .build(),
                        contentDescription = course.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = palette.accent
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = course?.title ?: "Curso",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (course != null) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StudioProgressBar(
                            progress = course.progressFraction,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${course.completionPercent}%",
                            style = MaterialTheme.typography.labelLarge
                                .copy(fontWeight = FontWeight.Bold)
                                .merge(TabularNumericStyle),
                            color = palette.accent
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioSegmentedRow(modifier = Modifier.weight(1f)) {
                val isModules = uiState.viewMode == CourseEntity.VIEW_MODE_MODULES
                SegmentOption(
                    label = "Módulos",
                    selected = isModules,
                    onClick = { onSelectViewMode(CourseEntity.VIEW_MODE_MODULES) },
                    modifier = Modifier.weight(1f)
                )
                SegmentOption(
                    label = "Linear",
                    selected = !isModules,
                    onClick = { onSelectViewMode(CourseEntity.VIEW_MODE_LINEAR) },
                    modifier = Modifier.weight(1f)
                )
            }

            if (uiState.viewMode == CourseEntity.VIEW_MODE_MODULES) {
                StudioSecondaryButton(
                    text = "Criar Módulo",
                    icon = Icons.Rounded.Add,
                    onClick = { showCreateModuleDialog = true }
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Single virtualized flattened LazyColumn for 60fps+ even with hundreds of lessons.
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (uiState.viewMode == CourseEntity.VIEW_MODE_MODULES) {
                uiState.modules.forEach { group ->
                    item(
                        key = "hdr_${group.moduleName}",
                        contentType = "module_header"
                    ) {
                        ModuleHeaderRow(
                            group = group,
                            onToggleExpand = {
                                onToggleModuleExpanded(group.moduleName, group.isExpanded)
                            },
                            onRename = { renamingModule = group.moduleName }
                        )
                    }

                    if (group.isExpanded) {
                        if (group.lessons.isEmpty()) {
                            item(
                                key = "empty_${group.moduleName}",
                                contentType = "empty_module"
                            ) {
                                StudioCard(
                                    containerColor = palette.surfaceElevated,
                                    contentPadding = PaddingValues(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Nenhuma aula neste módulo ainda. Mova aulas para cá usando o botão de mover.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textMuted
                                    )
                                }
                            }
                        } else {
                            items(
                                items = group.lessons,
                                key = { "mod_${it.messageId}" },
                                contentType = { "lesson_row" }
                            ) { lesson ->
                                LessonRowCard(
                                    lesson = lesson,
                                    showModuleLabel = false,
                                    onRequestThumbnail = onRequestThumbnail,
                                    onClick = { onPlayLesson(lesson.messageId) },
                                    onMove = { movingLesson = lesson }
                                )
                            }
                        }
                    }
                }
            } else {
                items(
                    items = uiState.linearLessons,
                    key = { "lin_${it.messageId}" },
                    contentType = { "lesson_row" }
                ) { lesson ->
                    LessonRowCard(
                        lesson = lesson,
                        showModuleLabel = true,
                        onRequestThumbnail = onRequestThumbnail,
                        onClick = { onPlayLesson(lesson.messageId) },
                        onMove = { movingLesson = lesson }
                    )
                }
            }
        }
    }

    if (showCreateModuleDialog) {
        ModuleNameDialog(
            title = "Criar Módulo",
            initialName = "",
            onDismiss = { showCreateModuleDialog = false },
            onConfirm = { newName ->
                onCreateModule(newName)
                showCreateModuleDialog = false
            }
        )
    }

    renamingModule?.let { oldName ->
        ModuleNameDialog(
            title = "Renomear Módulo",
            initialName = oldName,
            onDismiss = { renamingModule = null },
            onConfirm = { newName ->
                onRenameModule(oldName, newName)
                renamingModule = null
            }
        )
    }

    movingLesson?.let { lesson ->
        MoveLessonDialog(
            lesson = lesson,
            moduleNames = uiState.customEmptyModules,
            onDismiss = { movingLesson = null },
            onSelectModule = { target ->
                onMoveLesson(lesson.messageId, target)
                movingLesson = null
            }
        )
    }
}

@Composable
private fun SegmentOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = TeleStudyTheme.palette
    val shape = RoundedCornerShape((TeleStudyTheme.metrics.cardCornerRadius.value * 0.6f).dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) palette.accent else Color.Transparent)
            .bounceClick(pressedScale = 0.97f, onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (selected) palette.onAccent else palette.textMuted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ModuleHeaderRow(
    group: ModuleGroupUiModel,
    onToggleExpand: () -> Unit,
    onRename: () -> Unit
) {
    val palette = TeleStudyTheme.palette

    StudioCard(
        onClick = onToggleExpand,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.moduleName,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${group.completedCount}/${group.totalCount} aulas",
                    style = MaterialTheme.typography.labelMedium.merge(TabularNumericStyle),
                    color = palette.textMuted
                )
            }
            StudioIconButton(
                icon = Icons.Rounded.Edit,
                contentDescription = "Renomear módulo",
                onClick = onRename,
                size = 32.dp,
                iconSize = 16.dp,
                containerColor = palette.surfaceElevated
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = if (group.isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = palette.textMuted
            )
        }

        Spacer(Modifier.height(8.dp))
        StudioProgressBar(progress = group.progressFraction, height = 4.dp)
    }
}

@Composable
private fun LessonRowCard(
    lesson: LessonUiModel,
    showModuleLabel: Boolean,
    onRequestThumbnail: (Int) -> Unit,
    onClick: () -> Unit,
    onMove: () -> Unit
) {
    val palette = TeleStudyTheme.palette
    val context = LocalContext.current
    val thumbShape = RoundedCornerShape(8.dp)

    LaunchedEffect(lesson.messageId, lesson.thumbnailPath, lesson.thumbnailFileId) {
        if (lesson.thumbnailPath == null && lesson.thumbnailFileId != 0) {
            onRequestThumbnail(lesson.thumbnailFileId)
        }
    }

    StudioCard(
        onClick = onClick,
        containerColor = palette.surfaceElevated,
        contentPadding = PaddingValues(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(124.dp)
                    .aspectRatio(16f / 9f)
                    .clip(thumbShape)
                    .background(palette.background)
                    .border(TeleStudyTheme.metrics.hairlineBorder, palette.border, thumbShape)
            ) {
                val thumbFile = lesson.thumbnailPath?.let { File(it) }
                if (thumbFile != null && thumbFile.exists()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(thumbFile)
                            .size(320, 180)
                            .build(),
                        contentDescription = lesson.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (lesson.isCompleted) {
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Rounded.PlayArrow
                        },
                        contentDescription = "Reproduzir",
                        tint = if (lesson.isCompleted) palette.accent else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = lesson.durationText,
                        style = MaterialTheme.typography.labelSmall.merge(TabularNumericStyle),
                        color = Color.White
                    )
                }
            }

            Spacer(Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = lesson.title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (showModuleLabel) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = lesson.moduleName,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (lesson.resumeLabel != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = lesson.resumeLabel,
                        style = MaterialTheme.typography.labelMedium.merge(TabularNumericStyle),
                        color = palette.accent
                    )
                } else if (lesson.isCompleted) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Concluída",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent
                    )
                }
            }

            Spacer(Modifier.width(6.dp))

            StudioIconButton(
                icon = Icons.Rounded.DriveFileMove,
                contentDescription = "Mover de módulo",
                onClick = onMove,
                size = 32.dp,
                iconSize = 16.dp,
                containerColor = palette.surfaceCard
            )
        }
    }
}

@Composable
private fun ModuleNameDialog(
    title: String,
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val palette = TeleStudyTheme.palette
    var text by remember { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceCard,
        title = { Text(title, color = palette.textPrimary) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Nome do módulo") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = { onConfirm(text) }
            ) {
                Text("Salvar", color = palette.accent)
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
private fun MoveLessonDialog(
    lesson: LessonUiModel,
    moduleNames: kotlinx.collections.immutable.ImmutableList<String>,
    onDismiss: () -> Unit,
    onSelectModule: (String) -> Unit
) {
    val palette = TeleStudyTheme.palette
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceCard,
        title = { Text("Mover aula", color = palette.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = lesson.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textMuted,
                    maxLines = 2
                )
                moduleNames.forEach { moduleName ->
                    val current = moduleName == lesson.moduleName
                    StudioCard(
                        onClick = { onSelectModule(moduleName) },
                        containerColor = if (current) palette.accent.copy(alpha = 0.16f) else palette.surfaceElevated,
                        borderColor = if (current) palette.accent else palette.border,
                        contentPadding = PaddingValues(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = moduleName,
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.textPrimary
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar", color = palette.textMuted)
            }
        }
    )
}
