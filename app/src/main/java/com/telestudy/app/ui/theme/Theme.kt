package com.telestudy.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.telestudy.app.data.preferences.AccentPalette
import com.telestudy.app.data.preferences.BaseTheme
import com.telestudy.app.data.preferences.UserPreferences

@Immutable
data class StudioMetrics(
    val cardCornerRadius: Dp = 14.dp,
    val hairlineBorder: Dp = 0.75.dp
)

val LocalStudioPalette = staticCompositionLocalOf {
    BaseTheme.DARK_OBSIDIAN.toStudioPalette(Color(AccentPalette.EmeraldFocus.colorHex))
}

val LocalStudioMetrics = staticCompositionLocalOf {
    StudioMetrics()
}

object TeleStudyTheme {
    val palette: StudioPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalStudioPalette.current

    val metrics: StudioMetrics
        @Composable
        @ReadOnlyComposable
        get() = LocalStudioMetrics.current
}

@Composable
fun TeleStudyTheme(
    preferences: UserPreferences,
    content: @Composable () -> Unit
) {
    val accentColor = Color(preferences.accentColorHex)
    val palette = preferences.baseTheme.toStudioPalette(accentColor)
    val cornerRadius = preferences.cardCornerRadiusDp.dp
    val metrics = StudioMetrics(cardCornerRadius = cornerRadius)

    val colorScheme = darkColorScheme(
        primary = palette.accent,
        onPrimary = palette.onAccent,
        secondary = palette.accent,
        onSecondary = palette.onAccent,
        background = palette.background,
        onBackground = palette.textPrimary,
        surface = palette.surfaceCard,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceElevated,
        onSurfaceVariant = palette.textMuted,
        outline = palette.border,
        outlineVariant = palette.border,
        error = palette.danger
    )

    val shapes = Shapes(
        small = RoundedCornerShape((cornerRadius.value * 0.65f).dp),
        medium = RoundedCornerShape(cornerRadius),
        large = RoundedCornerShape((cornerRadius.value * 1.25f).dp)
    )

    CompositionLocalProvider(
        LocalStudioPalette provides palette,
        LocalStudioMetrics provides metrics
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = TeleStudyTypography,
            shapes = shapes,
            content = content
        )
    }
}
