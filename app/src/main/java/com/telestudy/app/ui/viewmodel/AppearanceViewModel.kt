package com.telestudy.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.telestudy.app.data.preferences.BaseTheme
import com.telestudy.app.data.preferences.UserPreferencesRepository
import com.telestudy.app.data.telegram.TdLibManager
import com.telestudy.app.ui.model.AppearanceUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

class AppearanceViewModel(
    private val preferencesRepository: UserPreferencesRepository,
    private val tdLibManager: TdLibManager
) : ViewModel() {

    private val cacheSizeText = MutableStateFlow("Calculando...")
    private val isClearingCache = MutableStateFlow(false)

    init {
        refreshCacheSize()
    }

    val uiState: StateFlow<AppearanceUiState> = combine(
        preferencesRepository.preferencesFlow,
        tdLibManager.authState,
        tdLibManager.authError,
        cacheSizeText,
        isClearingCache
    ) { prefs, auth, error, cacheText, clearing ->
        AppearanceUiState(
            preferences = prefs,
            selectedTheme = prefs.baseTheme,
            authState = auth,
            authError = error,
            cacheSizeText = cacheText,
            isClearingCache = clearing
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AppearanceUiState()
        )

    fun selectBaseTheme(theme: BaseTheme) {
        viewModelScope.launch { preferencesRepository.setBaseTheme(theme) }
    }

    fun setAccentColor(colorHex: Long) {
        viewModelScope.launch { preferencesRepository.setAccentColor(colorHex) }
    }

    fun setCardCornerRadius(radiusDp: Float) {
        viewModelScope.launch { preferencesRepository.setCardCornerRadius(radiusDp) }
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val bytes = tdLibManager.calculateCacheSizeBytes()
            cacheSizeText.value = formatBytes(bytes)
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            isClearingCache.value = true
            tdLibManager.clearTdLibMediaCache()
            cacheSizeText.value = formatBytes(tdLibManager.calculateCacheSizeBytes())
            isClearingCache.value = false
        }
    }

    fun logoutTelegram() {
        viewModelScope.launch { tdLibManager.logout() }
    }

    fun submitApiParameters(apiId: Int, apiHash: String) {
        viewModelScope.launch { tdLibManager.submitApiParameters(apiId, apiHash) }
    }

    fun submitPhone(phone: String) {
        viewModelScope.launch { tdLibManager.submitPhoneNumber(phone) }
    }

    fun submitCode(code: String) {
        viewModelScope.launch { tdLibManager.submitAuthCode(code) }
    }

    fun submitPassword(password: String) {
        viewModelScope.launch { tdLibManager.submitPassword(password) }
    }

    private fun formatBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(Locale.US, "%.2f GB", mb / 1024.0)
        } else {
            String.format(Locale.US, "%.1f MB", mb)
        }
    }

    class Factory(
        private val preferencesRepository: UserPreferencesRepository,
        private val tdLibManager: TdLibManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AppearanceViewModel(preferencesRepository, tdLibManager) as T
        }
    }
}
