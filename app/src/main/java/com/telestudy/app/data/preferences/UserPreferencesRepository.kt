package com.telestudy.app.data.preferences

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "telestudy_prefs")

enum class BaseTheme(val label: String) {
    DARK_OBSIDIAN("Dark Obsidian"),
    MIDNIGHT_SLATE("Midnight Slate"),
    WARM_CHARCOAL("Warm Charcoal"),
    AMOLED_BLACK("Amoled Pitch Black")
}

@Immutable
data class AccentPreset(
    val name: String,
    val colorHex: Long
)

object AccentPalette {
    val EmeraldFocus = AccentPreset("Emerald Focus", 0xFF10B981)
    val ElectricCyan = AccentPreset("Electric Cyan", 0xFF06B6D4)
    val AmberStudy = AccentPreset("Amber Study", 0xFFF59E0B)
    val CrimsonRed = AccentPreset("Crimson Red", 0xFFEF4444)
    val VioletEdge = AccentPreset("Violet Edge", 0xFF8B5CF6)

    val presets = listOf(
        EmeraldFocus,
        ElectricCyan,
        AmberStudy,
        CrimsonRed,
        VioletEdge
    )
}

@Immutable
data class UserPreferences(
    val baseTheme: BaseTheme = BaseTheme.DARK_OBSIDIAN,
    val accentColorHex: Long = AccentPalette.EmeraldFocus.colorHex,
    val cardCornerRadiusDp: Float = 14f,
    val tdApiId: Int = 0,
    val tdApiHash: String = ""
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val BASE_THEME = stringPreferencesKey("base_theme")
        val ACCENT_COLOR = longPreferencesKey("accent_color")
        val CARD_CORNER_RADIUS = floatPreferencesKey("card_corner_radius")
        val TD_API_ID = intPreferencesKey("td_api_id")
        val TD_API_HASH = stringPreferencesKey("td_api_hash")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        val themeName = prefs[Keys.BASE_THEME] ?: BaseTheme.DARK_OBSIDIAN.name
        val baseTheme = BaseTheme.entries.firstOrNull { it.name == themeName }
            ?: BaseTheme.DARK_OBSIDIAN
        UserPreferences(
            baseTheme = baseTheme,
            accentColorHex = prefs[Keys.ACCENT_COLOR] ?: AccentPalette.EmeraldFocus.colorHex,
            cardCornerRadiusDp = (prefs[Keys.CARD_CORNER_RADIUS] ?: 14f).coerceIn(6f, 24f),
            tdApiId = prefs[Keys.TD_API_ID] ?: 0,
            tdApiHash = prefs[Keys.TD_API_HASH] ?: ""
        )
    }

    suspend fun getSnapshot(): UserPreferences = preferencesFlow.first()

    suspend fun setBaseTheme(theme: BaseTheme) {
        context.dataStore.edit { it[Keys.BASE_THEME] = theme.name }
    }

    suspend fun setAccentColor(colorHex: Long) {
        context.dataStore.edit { it[Keys.ACCENT_COLOR] = colorHex }
    }

    suspend fun setCardCornerRadius(radiusDp: Float) {
        context.dataStore.edit { it[Keys.CARD_CORNER_RADIUS] = radiusDp.coerceIn(6f, 24f) }
    }

    suspend fun saveTdApiCredentials(apiId: Int, apiHash: String) {
        context.dataStore.edit {
            it[Keys.TD_API_ID] = apiId
            it[Keys.TD_API_HASH] = apiHash.trim()
        }
    }

    suspend fun clearTdApiCredentials() {
        context.dataStore.edit {
            it.remove(Keys.TD_API_ID)
            it.remove(Keys.TD_API_HASH)
        }
    }
}
