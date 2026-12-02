package com.telestudy.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.telestudy.app.data.telegram.TdAuthState
import com.telestudy.app.data.telegram.TelegramChatSummary
import com.telestudy.app.ui.model.CourseUiModel
import com.telestudy.app.ui.model.CoursesUiState
import com.telestudy.app.ui.theme.StudioCard
import com.telestudy.app.ui.theme.StudioIconButton
import com.telestudy.app.ui.theme.StudioPrimaryButton
import com.telestudy.app.ui.theme.StudioProgressBar
import com.telestudy.app.ui.theme.StudioSecondaryButton
import com.telestudy.app.ui.theme.TabularNumericStyle
import com.telestudy.app.ui.theme.TeleStudyTheme
import com.telestudy.app.ui.theme.bounceClick
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoursesScreen(
    uiState: CoursesUiState,
    onOpenCourse: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onSearchChats: (String) -> Unit,
    onImportCourse: (TelegramChatSummary, () -> Unit) -> Unit,
    onSaveCustomization: (Long, String, Uri?, Boolean) -> Unit,
    onUpdateDailyGoal: (Long, Int) -> Unit,
    onDeleteCourse: (Long) -> Unit,
    onSubmitApiParameters: (Int, String) -> Unit,
    onSubmitPhone: (String) -> Unit,
    onSubmitCode: (String) -> Unit,
    onSubmitPassword: (String) -> Unit
) {
    val palette = TeleStudyTheme.palette
    var showImportSheet by remember { mutableStateOf(false) }
    var editingCourse by remember { mutableStateOf<CourseUiModel?>(null) }
    var goalCourse by remember { mutableStateOf<CourseUiModel?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "TeleStudy",
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.textPrimary
                )
            }

            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(palette.surfaceCard)
                    .border(TeleStudyTheme.metrics.hairlineBorder, palette.border, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocalFireDepartment,
                    contentDescription = "Sequência de dias",
                    tint = palette.accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "${uiState.streakDays} dias",
                    style = MaterialTheme.typography.labelLarge.merge(TabularNumericStyle),
                    color = palette.textPrimary
                )
            }

            Spacer(Modifier.width(8.dp))

            StudioIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "Aparência e Conta",
                onClick = onOpenSettings
            )
        }

        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            StudioPrimaryButton(
                text = "Escolher Curso",
                icon = Icons.Rounded.Add,
                onClick = { showImportSheet = true },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(12.dp))

        if (uiState.courses.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                StudioCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VideoLibrary,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "Sua estante está limpa",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Toque em \"Escolher Curso\" para importar apenas os canais e grupos que você deseja estudar.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textMuted
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(
                    items = uiState.courses,
                    key = { it.chatId },
                    contentType = { "course_card" }
                ) { course ->
                    CourseShelfCard(
                        course = course,
                        onOpen = { onOpenCourse(course.chatId) },
                        onEdit = { editingCourse = course },
                        onEditGoal = { goalCourse = course }
                    )
                }
            }
        }
    }

    if (showImportSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var searchQuery by remember { mutableStateOf("") }

        LaunchedEffect(uiState.authState) {
            if (uiState.authState == TdAuthState.Ready) {
                onSearchChats(searchQuery)
            }
        }

        ModalBottomSheet(
            onDismissRequest = {
                if (!uiState.importProgress.isImporting) showImportSheet = false
            },
            sheetState = sheetState,
            containerColor = palette.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Escolher Curso",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary
                )

                if (uiState.authState != TdAuthState.Ready) {
                    TelegramAuthSection(
                        authState = uiState.authState,
                        authError = uiState.authError,
                        onSubmitApiParameters = onSubmitApiParameters,
                        onSubmitPhone = onSubmitPhone,
                        onSubmitCode = onSubmitCode,
                        onSubmitPassword = onSubmitPassword
                    )
                } else if (uiState.importProgress.isImporting) {
                    StudioCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                color = palette.accent,
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.5.dp
                            )
                            Column {
                                Text(
                                    text = uiState.importProgress.statusText,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = "Extraindo aulas e organizando módulos...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textMuted
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = {
                            searchQuery = it
                            onSearchChats(it)
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.Search, contentDescription = null)
                        },
                        placeholder = { Text("Buscar canal ou grupo...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (uiState.isLoadingChats) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = palette.accent)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = uiState.availableChats,
                                key = { it.chatId },
                                contentType = { "telegram_chat_row" }
                            ) { chat ->
                                TelegramChatPickerRow(
                                    chat = chat,
                                    onSelect = {
                                        onImportCourse(chat) { showImportSheet = false }
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }

    editingCourse?.let { course ->
        CourseEditDialog(
            course = course,
            onDismiss = { editingCourse = null },
            onSave = { title, pickedUri, keepCover ->
                onSaveCustomization(course.chatId, title, pickedUri, keepCover)
                editingCourse = null
            },
            onDelete = {
                onDeleteCourse(course.chatId)
                editingCourse = null
            }
        )
    }

    goalCourse?.let { course ->
        DailyGoalDialog(
            course = course,
            onDismiss = { goalCourse = null },
            onSave = { minutes ->
                onUpdateDailyGoal(course.chatId, minutes)
                goalCourse = null
            }
        )
    }
}

@Composable
private fun CourseShelfCard(
    course: CourseUiModel,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onEditGoal: () -> Unit
) {
    val palette = TeleStudyTheme.palette
    val context = LocalContext.current
    val coverCorner = RoundedCornerShape((TeleStudyTheme.metrics.cardCornerRadius.value * 0.72f).dp)

    StudioCard(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val coverPath = course.coverPath?.takeIf { it.isNotBlank() }
            var coverLoadFailed by remember(coverPath) { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(coverCorner)
                    .background(palette.surfaceElevated)
                    .border(TeleStudyTheme.metrics.hairlineBorder, palette.border, coverCorner),
                contentAlignment = Alignment.Center
            ) {
                if (coverPath != null && !coverLoadFailed) {
                    val coverRequest = remember(coverPath, context) {
                        ImageRequest.Builder(context)
                            .data(File(coverPath))
                            .memoryCacheKey(coverPath)
                            .diskCacheKey(coverPath)
                            .size(192)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = coverRequest,
                        contentDescription = course.title,
                        contentScale = ContentScale.Crop,
                        onError = { coverLoadFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = course.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${course.completionPercent}%",
                        style = MaterialTheme.typography.titleMedium
                            .copy(fontWeight = FontWeight.Bold)
                            .merge(TabularNumericStyle),
                        color = palette.accent
                    )
                    Spacer(Modifier.width(6.dp))
                    StudioIconButton(
                        icon = Icons.Rounded.Edit,
                        contentDescription = "Editar curso",
                        onClick = onEdit,
                        size = 30.dp,
                        iconSize = 15.dp,
                        containerColor = palette.surfaceElevated
                    )
                }

                Spacer(Modifier.height(6.dp))

                Text(
                    text = "${course.completedLessons}/${course.totalLessons} aulas • ${course.watchedText} / ${course.totalText}",
                    style = MaterialTheme.typography.bodyMedium.merge(TabularNumericStyle),
                    color = palette.textMuted
                )

                Spacer(Modifier.height(8.dp))

                StudioProgressBar(progress = course.progressFraction)

                Spacer(Modifier.height(6.dp))

                Text(
                    text = course.remainingText,
                    style = MaterialTheme.typography.labelMedium.merge(TabularNumericStyle),
                    color = palette.textMuted
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        val goalShape = RoundedCornerShape((TeleStudyTheme.metrics.cardCornerRadius.value * 0.6f).dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(goalShape)
                .background(palette.surfaceElevated)
                .border(TeleStudyTheme.metrics.hairlineBorder, palette.border, goalShape)
                .bounceClick(pressedScale = 0.985f, onClick = onEditGoal)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Flag,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                val goalText = if (course.dailyGoalMinutes > 0) {
                    "Meta de hoje: ${course.todayStudiedMinutes} / ${course.dailyGoalMinutes} min"
                } else {
                    "Definir meta de hoje"
                }
                Text(
                    text = goalText,
                    style = MaterialTheme.typography.labelLarge.merge(TabularNumericStyle),
                    color = palette.textPrimary
                )
                if (course.dailyGoalMinutes > 0) {
                    Spacer(Modifier.height(4.dp))
                    StudioProgressBar(
                        progress = (course.todayStudiedMinutes.toFloat() / course.dailyGoalMinutes.toFloat())
                            .coerceIn(0f, 1f),
                        height = 3.dp
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Ajustar",
                style = MaterialTheme.typography.labelMedium,
                color = palette.accent
            )
        }
    }
}

@Composable
private fun TelegramChatPickerRow(
    chat: TelegramChatSummary,
    onSelect: () -> Unit
) {
    val palette = TeleStudyTheme.palette
    val context = LocalContext.current

    StudioCard(
        onClick = onSelect,
        contentPadding = PaddingValues(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val avatarPath = chat.avatarPath?.takeIf { it.isNotBlank() }
            var avatarLoadFailed by remember(avatarPath) { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                if (avatarPath != null && !avatarLoadFailed) {
                    val avatarRequest = remember(avatarPath, context) {
                        ImageRequest.Builder(context)
                            .data(File(avatarPath))
                            .memoryCacheKey(avatarPath)
                            .diskCacheKey(avatarPath)
                            .size(128)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = avatarRequest,
                        contentDescription = chat.title,
                        contentScale = ContentScale.Crop,
                        onError = { avatarLoadFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = chat.title.take(2).uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.accent
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chat.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = chat.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textMuted
                )
            }
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Importar",
                tint = palette.accent
            )
        }
    }
}

@Composable
private fun CourseEditDialog(
    course: CourseUiModel,
    onDismiss: () -> Unit,
    onSave: (String, Uri?, Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val palette = TeleStudyTheme.palette
    var title by remember { mutableStateOf(course.title) }
    var pickedCoverUri by remember { mutableStateOf<Uri?>(null) }
    var keepExistingCover by remember { mutableStateOf(true) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedCoverUri = uri
            keepExistingCover = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceCard,
        title = {
            Text("Personalizar Curso", color = palette.textPrimary)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nome visual") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                StudioSecondaryButton(
                    text = if (pickedCoverUri != null) "Capa selecionada" else "Escolher Foto de Capa",
                    icon = Icons.Rounded.Image,
                    onClick = {
                        imagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                StudioSecondaryButton(
                    text = "Remover curso da estante",
                    icon = Icons.Rounded.DeleteOutline,
                    tint = palette.danger,
                    onClick = onDelete,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(title, pickedCoverUri, keepExistingCover) }) {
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
private fun DailyGoalDialog(
    course: CourseUiModel,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
    val palette = TeleStudyTheme.palette
    var minutesInput by remember {
        mutableStateOf(if (course.dailyGoalMinutes > 0) course.dailyGoalMinutes.toString() else "45")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceCard,
        title = { Text("Meta diária (${course.title})", color = palette.textPrimary) },
        text = {
            OutlinedTextField(
                value = minutesInput,
                onValueChange = { minutesInput = it.filter(Char::isDigit) },
                label = { Text("Minutos por dia (0 remove a meta)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(minutesInput.toIntOrNull() ?: 0) }) {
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
