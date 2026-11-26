package com.telestudy.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.telestudy.app.data.preferences.AccentPalette
import com.telestudy.app.data.preferences.BaseTheme
import com.telestudy.app.data.telegram.TdAuthState
import com.telestudy.app.ui.model.AppearanceUiState
import com.telestudy.app.ui.theme.StudioCard
import com.telestudy.app.ui.theme.StudioIconButton
import com.telestudy.app.ui.theme.StudioPrimaryButton
import com.telestudy.app.ui.theme.StudioSecondaryButton
import com.telestudy.app.ui.theme.TabularNumericStyle
import com.telestudy.app.ui.theme.TeleStudyTheme
import com.telestudy.app.ui.theme.bounceClick
import com.telestudy.app.ui.theme.toStudioPalette
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
fun AppearanceAccountScreen(
    uiState: AppearanceUiState,
    onBack: () -> Unit,
    onSelectBaseTheme: (BaseTheme) -> Unit,
    onSetAccentColor: (Long) -> Unit,
    onSetCardCornerRadius: (Float) -> Unit,
    onClearCompletedCache: () -> Unit,
    onClearAllCache: () -> Unit,
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit,
    onDismissBanner: () -> Unit,
    onLogoutTelegram: () -> Unit,
    onSubmitApiParameters: (Int, String) -> Unit,
    onSubmitPhone: (String) -> Unit,
    onSubmitCode: (String) -> Unit,
    onSubmitPassword: (String) -> Unit
) {
    val palette = TeleStudyTheme.palette
    val currentColor = Color(uiState.preferences.accentColorHex)
    val argb = currentColor.toArgb()
    val red = (argb shr 16) and 0xFF
    val green = (argb shr 8) and 0xFF
    val blue = argb and 0xFF

    var hexInput by remember(uiState.preferences.accentColorHex) {
        mutableStateOf(String.format("%06X", argb and 0xFFFFFF))
    }
    var confirmClearCompleted by remember { mutableStateOf(false) }
    var confirmClearAll by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) onExportBackup(uri)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportBackup(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
            Text(
                text = "Aparência & Conta",
                style = MaterialTheme.typography.headlineMedium,
                color = palette.textPrimary
            )
        }

        uiState.statusBannerMessage?.let { banner ->
            StudioCard(
                containerColor = palette.accent.copy(alpha = 0.14f),
                borderColor = palette.accent,
                contentPadding = PaddingValues(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = banner,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    StudioIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Fechar aviso",
                        onClick = onDismissBanner,
                        size = 28.dp,
                        iconSize = 15.dp
                    )
                }
            }
        }

        // Base Themes
        StudioCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Tema Base",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BaseTheme.entries.forEach { theme ->
                    val preview = theme.toStudioPalette(palette.accent)
                    val selected = uiState.selectedTheme == theme
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(preview.surfaceCard)
                            .border(
                                if (selected) 1.5.dp else TeleStudyTheme.metrics.hairlineBorder,
                                if (selected) palette.accent else preview.border,
                                RoundedCornerShape(10.dp)
                            )
                            .bounceClick { onSelectBaseTheme(theme) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(preview.background)
                                .border(1.dp, preview.border, CircleShape)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = theme.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = preview.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selecionado",
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Accent Palette + Custom RGB/HEX
        StudioCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Cor de Destaque",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AccentPalette.presets.forEach { preset ->
                    val selected = uiState.preferences.accentColorHex == preset.colorHex
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(preset.colorHex))
                            .then(
                                if (selected) {
                                    Modifier.border(2.5.dp, palette.textPrimary, CircleShape)
                                } else {
                                    Modifier
                                }
                            )
                            .bounceClick { onSetAccentColor(preset.colorHex) }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            RgbSliderRow("R", red, Color(0xFFEF4444)) { newR ->
                onSetAccentColor((0xFF000000L or (newR.toLong() shl 16) or (green.toLong() shl 8) or blue.toLong()))
            }
            RgbSliderRow("G", green, Color(0xFF10B981)) { newG ->
                onSetAccentColor((0xFF000000L or (red.toLong() shl 16) or (newG.toLong() shl 8) or blue.toLong()))
            }
            RgbSliderRow("B", blue, Color(0xFF3B82F6)) { newB ->
                onSetAccentColor((0xFF000000L or (red.toLong() shl 16) or (green.toLong() shl 8) or newB.toLong()))
            }

            Spacer(Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.accent)
                )
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        val cleaned = raw.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
                        hexInput = cleaned
                        if (cleaned.length == 6) {
                            cleaned.toLongOrNull(16)?.let { rgb ->
                                onSetAccentColor(0xFF000000L or rgb)
                            }
                        }
                    },
                    prefix = { Text("#") },
                    label = { Text("HEX personalizado") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Card Corner Radius
        StudioCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Arredondamento dos Cards",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${uiState.preferences.cardCornerRadiusDp.roundToInt()} dp",
                    style = MaterialTheme.typography.labelLarge.merge(TabularNumericStyle),
                    color = palette.accent
                )
            }
            Slider(
                value = uiState.preferences.cardCornerRadiusDp,
                onValueChange = onSetCardCornerRadius,
                valueRange = 6f..24f,
                colors = SliderDefaults.colors(
                    thumbColor = palette.accent,
                    activeTrackColor = palette.accent
                )
            )
        }

        // Smart Storage & Video Cache Management
        StudioCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(14.dp)
        ) {
            Text(
                text = "Armazenamento & Cache de Vídeos",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Espaço ocupado: ${uiState.cacheSizeText}",
                style = MaterialTheme.typography.bodyMedium.merge(TabularNumericStyle),
                color = palette.textMuted
            )
            Spacer(Modifier.height(10.dp))

            StudioSecondaryButton(
                text = if (uiState.isClearingCache) "Limpando..." else "Limpar aulas já concluídas",
                icon = Icons.Rounded.DeleteSweep,
                enabled = !uiState.isClearingCache,
                onClick = { confirmClearCompleted = true },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            StudioSecondaryButton(
                text = if (uiState.isClearingCache) "Limpando..." else "Limpar todo o cache de mídia",
                icon = Icons.Rounded.CleaningServices,
                tint = palette.danger,
                enabled = !uiState.isClearingCache,
                onClick = { confirmClearAll = true },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Local Progress Backup (.json)
        StudioCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(14.dp)
        ) {
            Text(
                text = "Backup Local do Progresso",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Exporte ou restaure cursos, progresso das aulas, módulos, cronograma, histórico e anotações em um arquivo .json.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textMuted
            )
            Spacer(Modifier.height(10.dp))
            StudioPrimaryButton(
                text = if (uiState.isBusyBackup) "Processando..." else "Exportar Backup (.json)",
                icon = Icons.Rounded.FileUpload,
                enabled = !uiState.isBusyBackup,
                onClick = {
                    val fileName = "TeleStudy_Backup_${LocalDate.now()}.json"
                    exportLauncher.launch(fileName)
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            StudioSecondaryButton(
                text = if (uiState.isBusyBackup) "Processando..." else "Restaurar Backup (.json)",
                icon = Icons.Rounded.FileDownload,
                enabled = !uiState.isBusyBackup,
                onClick = {
                    importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Telegram Account
        StudioCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(14.dp)
        ) {
            Text(
                text = "Conta Telegram",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            Spacer(Modifier.height(10.dp))

            if (uiState.authState == TdAuthState.Ready) {
                StudioSecondaryButton(
                    text = "Logout do Telegram",
                    icon = Icons.Rounded.Logout,
                    tint = palette.danger,
                    onClick = onLogoutTelegram,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                TelegramAuthSection(
                    authState = uiState.authState,
                    authError = uiState.authError,
                    onSubmitApiParameters = onSubmitApiParameters,
                    onSubmitPhone = onSubmitPhone,
                    onSubmitCode = onSubmitCode,
                    onSubmitPassword = onSubmitPassword
                )
            }
        }
    }

    if (confirmClearCompleted) {
        AlertDialog(
            onDismissRequest = { confirmClearCompleted = false },
            containerColor = palette.surfaceCard,
            title = { Text("Limpar aulas concluídas?", color = palette.textPrimary) },
            text = {
                Text(
                    "Os arquivos de vídeo das aulas já marcadas como concluídas serão removidos do cache local. Seu progresso, anotações e histórico serão mantidos.",
                    color = palette.textMuted
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearCompleted = false
                    onClearCompletedCache()
                }) {
                    Text("Limpar", color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearCompleted = false }) {
                    Text("Cancelar", color = palette.textMuted)
                }
            }
        )
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            containerColor = palette.surfaceCard,
            title = { Text("Limpar todo o cache de mídia?", color = palette.textPrimary) },
            text = {
                Text(
                    "Todos os vídeos baixados ou em cache serão removidos do dispositivo. O login do Telegram e todo o seu progresso permanecem intactos.",
                    color = palette.textMuted
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAll = false
                    onClearAllCache()
                }) {
                    Text("Limpar tudo", color = palette.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) {
                    Text("Cancelar", color = palette.textMuted)
                }
            }
        )
    }
}

@Composable
private fun RgbSliderRow(
    channel: String,
    value: Int,
    trackColor: Color,
    onChange: (Int) -> Unit
) {
    val palette = TeleStudyTheme.palette
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = channel,
            style = MaterialTheme.typography.labelLarge,
            color = palette.textMuted,
            modifier = Modifier.width(18.dp)
        )
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = trackColor,
                activeTrackColor = trackColor
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value.toString().padStart(3, ' '),
            style = MaterialTheme.typography.labelMedium.merge(TabularNumericStyle),
            color = palette.textMuted,
            modifier = Modifier.width(32.dp)
        )
    }
}
