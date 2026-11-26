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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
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
import com.telestudy.app.ui.theme.StudioSecondaryButton
import com.telestudy.app.ui.theme.TabularNumericStyle
import com.telestudy.app.ui.theme.TeleStudyTheme
import com.telestudy.app.ui.theme.bounceClick
import com.telestudy.app.ui.theme.toStudioPalette
import kotlin.math.roundToInt

@Composable
fun AppearanceAccountScreen(
    uiState: AppearanceUiState,
    onBack: () -> Unit,
    onSelectBaseTheme: (BaseTheme) -> Unit,
    onSetAccentColor: (Long) -> Unit,
    onSetCardCornerRadius: (Float) -> Unit,
    onClearCache: () -> Unit,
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

        // TDLib Cache & Account
        StudioCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(14.dp)
        ) {
            Text(
                text = "Armazenamento e Conta Telegram",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Cache de mídia da TDLib: ${uiState.cacheSizeText}",
                style = MaterialTheme.typography.bodyMedium.merge(TabularNumericStyle),
                color = palette.textMuted
            )
            Spacer(Modifier.height(10.dp))

            StudioSecondaryButton(
                text = if (uiState.isClearingCache) "Limpando..." else "Limpar Cache da TDLib",
                icon = Icons.Rounded.CleaningServices,
                enabled = !uiState.isClearingCache,
                onClick = onClearCache,
                modifier = Modifier.fillMaxWidth()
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
