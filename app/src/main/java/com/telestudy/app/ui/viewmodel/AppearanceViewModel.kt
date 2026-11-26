package com.telestudy.app.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.telestudy.app.data.backup.BackupManager
import com.telestudy.app.data.local.dao.LessonDao
import com.telestudy.app.data.preferences.BaseTheme
import com.telestudy.app.data.preferences.UserPreferencesRepository
import com.telestudy.app.data.telegram.OfflineDownloadManager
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
    private val tdLibManager: TdLibManager,
    private val lessonDao: LessonDao,
    private val offlineDownloadManager: OfflineDownloadManager,
    private val backupManager: BackupManager
) : ViewModel() {

    private val cacheSizeText = MutableStateFlow("Calculando...")
    private val isClearingCache = MutableStateFlow(false)
    private val isBusyBackup = MutableStateFlow(false)
    private val statusBannerMessage = MutableStateFlow<String?>(null)

    init {
        refreshCacheSize()
    }

    private val storageStatusFlow = combine(
        cacheSizeText,
        isClearingCache,
        isBusyBackup,
        statusBannerMessage
    ) { cacheText, clearing, busyBackup, banner ->
        StorageAndBackupBundle(cacheText, clearing, busyBackup, banner)
    }

    val uiState: StateFlow<AppearanceUiState> = combine(
        preferencesRepository.preferencesFlow,
        tdLibManager.authState,
        tdLibManager.authError,
        storageStatusFlow
    ) { prefs, auth, error, storage ->
        AppearanceUiState(
            preferences = prefs,
            selectedTheme = prefs.baseTheme,
            authState = auth,
            authError = error,
            cacheSizeText = storage.cacheText,
            isClearingCache = storage.clearing,
            isBusyBackup = storage.busyBackup,
            statusBannerMessage = storage.banner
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

    fun clearCompletedLessonsCache() {
        viewModelScope.launch(Dispatchers.IO) {
            isClearingCache.value = true
            val completed = lessonDao.getCompletedLessons()
            val fileIds = completed.map { it.fileId }.filter { it != 0 }.distinct()
            val msgIds = completed.map { it.messageId }.toSet()
            val removed = tdLibManager.clearCompletedLessonsCache(fileIds)
            offlineDownloadManager.clearStatesForMessageIds(msgIds)
            cacheSizeText.value = formatBytes(tdLibManager.calculateCacheSizeBytes())
            statusBannerMessage.value = "Cache de $removed aulas concluídas removido. Progresso mantido."
            isClearingCache.value = false
        }
    }

    fun clearCache() {
        viewModelScope.launch(Dispatchers.IO) {
            isClearingCache.value = true
            val allFileIds = lessonDao.getAllLessonFileIds().distinct()
            tdLibManager.clearTdLibMediaCache(allFileIds)
            offlineDownloadManager.clearAllStates()
            cacheSizeText.value = formatBytes(tdLibManager.calculateCacheSizeBytes())
            statusBannerMessage.value = "Todo o cache de mídia foi limpo. Login e progresso preservados."
            isClearingCache.value = false
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            isBusyBackup.value = true
            val result = backupManager.exportToUri(uri)
            statusBannerMessage.value = result.fold(
                onSuccess = { s ->
                    "Backup exportado: ${s.coursesCount} cursos, ${s.lessonsCount} aulas e ${s.notesCount} notas."
                },
                onFailure = { err ->
                    "Falha ao exportar backup: ${err.message}"
                }
            )
            isBusyBackup.value = false
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            isBusyBackup.value = true
            val result = backupManager.importFromUri(uri)
            statusBannerMessage.value = result.fold(
                onSuccess = { s ->
                    "Backup restaurado: ${s.coursesCount} cursos, ${s.lessonsCount} aulas e ${s.notesCount} notas."
                },
                onFailure = { err ->
                    "Falha ao restaurar backup: ${err.message}"
                }
            )
            isBusyBackup.value = false
        }
    }

    fun dismissBanner() {
        statusBannerMessage.value = null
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

    private data class StorageAndBackupBundle(
        val cacheText: String,
        val clearing: Boolean,
        val busyBackup: Boolean,
        val banner: String?
    )

    class Factory(
        private val preferencesRepository: UserPreferencesRepository,
        private val tdLibManager: TdLibManager,
        private val lessonDao: LessonDao,
        private val offlineDownloadManager: OfflineDownloadManager,
        private val backupManager: BackupManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AppearanceViewModel(
                preferencesRepository = preferencesRepository,
                tdLibManager = tdLibManager,
                lessonDao = lessonDao,
                offlineDownloadManager = offlineDownloadManager,
                backupManager = backupManager
            ) as T
        }
    }
}
