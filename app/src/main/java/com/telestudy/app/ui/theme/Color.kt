package com.telestudy.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.telestudy.app.data.preferences.BaseTheme

@Immutable
data class StudioPalette(
    val background: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val border: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val danger: Color = Color(0xFFEF4444),
    val success: Color = Color(0xFF10B981)
)

fun BaseTheme.toStudioPalette(accentColor: Color): StudioPalette {
    val onAccent = if (accentColor.luminance() > 0.45f) Color(0xFF09090B) else Color(0xFFFFFFFF)
    return when (this) {
        BaseTheme.DARK_OBSIDIAN -> StudioPalette(
            background = Color(0xFF09090B),
            surfaceCard = Color(0xFF18181B),
            surfaceElevated = Color(0xFF202024),
            border = Color(0xFF27272A),
            textPrimary = Color(0xFFF4F4F5),
            textMuted = Color(0xFF71717A),
            accent = accentColor,
            onAccent = onAccent
        )

        BaseTheme.MIDNIGHT_SLATE -> StudioPalette(
            background = Color(0xFF0B101B),
            surfaceCard = Color(0xFF151D2E),
            surfaceElevated = Color(0xFF1B253A),
            border = Color(0xFF1E2A41),
            textPrimary = Color(0xFFE2E8F0),
            textMuted = Color(0xFF64748B),
            accent = accentColor,
            onAccent = onAccent
        )

        BaseTheme.WARM_CHARCOAL -> StudioPalette(
            background = Color(0xFF12100E),
            surfaceCard = Color(0xFF1C1916),
            surfaceElevated = Color(0xFF24201C),
            border = Color(0xFF2A2621),
            textPrimary = Color(0xFFF5F5F4),
            textMuted = Color(0xFF78716C),
            accent = accentColor,
            onAccent = onAccent
        )

        BaseTheme.AMOLED_BLACK -> StudioPalette(
            background = Color(0xFF000000),
            surfaceCard = Color(0xFF0E0E10),
            surfaceElevated = Color(0xFF161619),
            border = Color(0xFF1A1A1E),
            textPrimary = Color(0xFFFFFFFF),
            textMuted = Color(0xFF808080),
            accent = accentColor,
            onAccent = onAccent
        )
    }
}
