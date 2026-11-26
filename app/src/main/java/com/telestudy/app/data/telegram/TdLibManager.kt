package com.telestudy.app.data.telegram

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import com.telestudy.app.BuildConfig
import com.telestudy.app.data.local.dao.CourseDao
import com.telestudy.app.data.local.dao.LessonDao
import com.telestudy.app.data.local.entity.CourseEntity
import com.telestudy.app.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

sealed interface TdAuthState {
    data object Uninitialized : TdAuthState
    data object WaitTdlibParameters : TdAuthState
    data object WaitPhoneNumber : TdAuthState
    data class WaitCode(val hint: String = "") : TdAuthState
    data class WaitPassword(val hint: String = "") : TdAuthState
    data object Ready : TdAuthState
    data object LoggingOut : TdAuthState
    data object Closed : TdAuthState
    data class Error(val message: String) : TdAuthState
}

@Immutable
data class TelegramChatSummary(
    val chatId: Long,
    val title: String,
    val subtitle: String,
    val avatarPath: String?,
    val avatarFileId: Int,
    val isChannel: Boolean
)

@Immutable
data class ImportProgressState(
    val isImporting: Boolean = false,
    val statusText: String = "",
    val scannedMessages: Int = 0,
    val foundVideos: Int = 0
)

class TdLibManager(
    private val context: Context,
    private val preferencesRepository: UserPreferencesRepository,
    private val courseDao: CourseDao,
    private val lessonDao: LessonDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val tdRootDir: File by lazy { File(context.filesDir, "tdlib") }
    private val tdDbDir: File by lazy { File(tdRootDir, "db") }
    private val tdFilesDir: File by lazy { File(tdRootDir, "files") }

    @Volatile
    private var client: Client? = null
    private val isInitializingClient = AtomicBoolean(false)

    private val _authState = MutableStateFlow<TdAuthState>(TdAuthState.Uninitialized)
    val authState: StateFlow<TdAuthState> = _authState.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _importProgress = MutableStateFlow(ImportProgressState())
    val importProgress: StateFlow<ImportProgressState> = _importProgress.asStateFlow()

    private val fileCache = ConcurrentHashMap<Int, TdApi.File>()
    private val _fileUpdates = MutableSharedFlow<TdApi.File>(extraBufferCapacity = 256)
    val fileUpdates: SharedFlow<TdApi.File> = _fileUpdates.asSharedFlow()

    private val lastDownloadSeekRequest = ConcurrentHashMap<Int, Long>()

    fun startIfNeeded() {
        if (client != null || !isInitializingClient.compareAndSet(false, true)) return
        scope.launch {
            try {
                Client.setLogMessageHandler(0) { _, _ -> }
            } catch (_: Throwable) {
            }
            tdDbDir.mkdirs()
            tdFilesDir.mkdirs()
            val created = Client.create(
                { obj -> handleUpdate(obj) },
                { _ -> },
                { _ -> }
            )
            client = created
            sendIgnoreResult(TdApi.SetLogVerbosityLevel(1))
            isInitializingClient.set(false)
        }
    }

    private fun handleUpdate(obj: TdApi.Object?) {
        when (obj) {
            is TdApi.UpdateAuthorizationState -> {
                handleAuthorizationState(obj.authorizationState)
            }

            is TdApi.UpdateFile -> {
                val file = obj.file ?: return
                fileCache[file.id] = file
                _fileUpdates.tryEmit(file)
                val local = file.local
                if (local != null && local.isDownloadingCompleted && local.path.isNotBlank()) {
                    scope.launch {
                        lessonDao.updateThumbnailPathByFileId(file.id, local.path)
                    }
                }
            }
        }
    }

    private fun handleAuthorizationState(state: TdApi.AuthorizationState?) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                scope.launch {
                    val prefs = preferencesRepository.getSnapshot()
                    if (prefs.tdApiId > 0 && prefs.tdApiHash.isNotBlank()) {
                        sendTdlibParameters(prefs.tdApiId, prefs.tdApiHash)
                    } else {
                        _authState.value = TdAuthState.WaitTdlibParameters
                    }
                }
            }

            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                _authError.value = null
                _authState.value = TdAuthState.WaitPhoneNumber
            }

            is TdApi.AuthorizationStateWaitCode -> {
                _authError.value = null
                _authState.value = TdAuthState.WaitCode()
            }

            is TdApi.AuthorizationStateWaitPassword -> {
                _authError.value = null
                _authState.value = TdAuthState.WaitPassword(hint = state.passwordHint.orEmpty())
            }

            is TdApi.AuthorizationStateReady -> {
                _authError.value = null
                _authState.value = TdAuthState.Ready
            }

            is TdApi.AuthorizationStateLoggingOut,
            is TdApi.AuthorizationStateClosing -> {
                _authState.value = TdAuthState.LoggingOut
            }

            is TdApi.AuthorizationStateClosed -> {
                _authState.value = TdAuthState.Closed
                client = null
                startIfNeeded()
            }
        }
    }

    suspend fun submitApiParameters(apiId: Int, apiHash: String) {
        if (apiId <= 0 || apiHash.isBlank()) {
            _authError.value = "Informe um API ID válido e o API Hash."
            return
        }
        _authError.value = null
        preferencesRepository.saveTdApiCredentials(apiId, apiHash)
        sendTdlibParameters(apiId, apiHash)
    }

    private suspend fun sendTdlibParameters(apiId: Int, apiHash: String) {
        val params = TdApi.SetTdlibParameters(
            false,
            tdDbDir.absolutePath,
            tdFilesDir.absolutePath,
            ByteArray(0),
            true,
            true,
            true,
            false,
            apiId,
            apiHash.trim(),
            "pt",
            Build.MODEL ?: "Android",
            Build.VERSION.RELEASE ?: "14",
            BuildConfig.VERSION_NAME
        )
        val result = sendSuspend(params)
        if (result is TdApi.Error) {
            _authError.value = result.message ?: "Erro ao configurar parâmetros da TDLib."
            _authState.value = TdAuthState.WaitTdlibParameters
        }
    }

    suspend fun submitPhoneNumber(phone: String) {
        val normalized = phone.trim()
        if (normalized.isEmpty()) {
            _authError.value = "Digite o número com DDI (ex: +5511999999999)."
            return
        }
        _authError.value = null
        val result = sendSuspend(TdApi.SetAuthenticationPhoneNumber(normalized, null))
        if (result is TdApi.Error) {
            _authError.value = result.message ?: "Não foi possível enviar o número."
        }
    }

    suspend fun submitAuthCode(code: String) {
        val normalized = code.trim()
        if (normalized.isEmpty()) {
            _authError.value = "Informe o código recebido no Telegram."
            return
        }
        _authError.value = null
        val result = sendSuspend(TdApi.CheckAuthenticationCode(normalized))
        if (result is TdApi.Error) {
            _authError.value = result.message ?: "Código inválido."
        }
    }

    suspend fun submitPassword(password: String) {
        if (password.isEmpty()) {
            _authError.value = "Digite sua senha de verificação em duas etapas."
            return
        }
        _authError.value = null
        val result = sendSuspend(TdApi.CheckAuthenticationPassword(password))
        if (result is TdApi.Error) {
            _authError.value = result.message ?: "Senha incorreta."
        }
    }

    suspend fun loadChannelsAndGroups(query: String = ""): List<TelegramChatSummary> =
        withContext(Dispatchers.IO) {
            if (_authState.value != TdAuthState.Ready) return@withContext emptyList()

            val trimmed = query.trim()
            val chatIds = LinkedHashSet<Long>()

            if (trimmed.isNotEmpty()) {
                val localSearch = sendSuspend(TdApi.SearchChats(trimmed, 60))
                if (localSearch is TdApi.Chats) {
                    localSearch.chatIds?.forEach { chatIds.add(it) }
                }
                val serverSearch = sendSuspend(TdApi.SearchChatsOnServer(trimmed, 40))
                if (serverSearch is TdApi.Chats) {
                    serverSearch.chatIds?.forEach { chatIds.add(it) }
                }
            } else {
                // Ensure TDLib loads chats into local cache; 404 means all chats loaded.
                sendSuspend(TdApi.LoadChats(TdApi.ChatListMain(), 100))
                val mainChats = sendSuspend(TdApi.GetChats(TdApi.ChatListMain(), 150))
                if (mainChats is TdApi.Chats) {
                    mainChats.chatIds?.forEach { chatIds.add(it) }
                }
                val archived = sendSuspend(TdApi.GetChats(TdApi.ChatListArchive(), 50))
                if (archived is TdApi.Chats) {
                    archived.chatIds?.forEach { chatIds.add(it) }
                }
            }

            coroutineScope {
                chatIds.map { chatId ->
                    async {
                        val chatObj = sendSuspend(TdApi.GetChat(chatId)) as? TdApi.Chat
                            ?: return@async null
                        val type = chatObj.type
                        val isChannelOrGroup = type is TdApi.ChatTypeSupergroup || type is TdApi.ChatTypeBasicGroup
                        if (!isChannelOrGroup) return@async null

                        val isChannel = (type as? TdApi.ChatTypeSupergroup)?.isChannel == true
                        val avatarFile = chatObj.photo?.small
                        val localPath = avatarFile?.local?.takeIf {
                            it.isDownloadingCompleted && it.path.isNotBlank()
                        }?.path

                        if (localPath == null && avatarFile != null && avatarFile.id != 0) {
                            sendIgnoreResult(TdApi.DownloadFile(avatarFile.id, 8, 0L, 0L, false))
                        }

                        TelegramChatSummary(
                            chatId = chatObj.id,
                            title = chatObj.title.orEmpty().ifBlank { "Canal sem título" },
                            subtitle = if (isChannel) "Canal" else "Grupo / Supergrupo",
                            avatarPath = localPath,
                            avatarFileId = avatarFile?.id ?: 0,
                            isChannel = isChannel
                        )
                    }
                }.awaitAll().filterNotNull()
            }
        }

    suspend fun importCourseFromChat(chat: TelegramChatSummary): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                _importProgress.value = ImportProgressState(
                    isImporting = true,
                    statusText = "Lendo histórico de \"${chat.title}\"..."
                )

                val allMessages = ArrayList<TdApi.Message>(512)
                var fromMessageId = 0L
                var safetyCounter = 0

                while (safetyCounter < 250) {
                    safetyCounter++
                    val response = sendSuspend(
                        TdApi.GetChatHistory(chat.chatId, fromMessageId, 0, 100, false)
                    )
                    if (response !is TdApi.Messages) break
                    val batch = response.messages ?: break
                    if (batch.isEmpty()) break

                    allMessages.addAll(batch)
                    val oldestId = batch.last().id
                    _importProgress.value = ImportProgressState(
                        isImporting = true,
                        statusText = "Analisando mensagens (${allMessages.size})...",
                        scannedMessages = allMessages.size
                    )
                    if (oldestId == fromMessageId) break
                    fromMessageId = oldestId
                }

                val existingCourse = courseDao.getCourse(chat.chatId)
                val existingLessons = lessonDao.getLessonsForCourse(chat.chatId)
                    .associateBy { it.messageId }

                val parsed = withContext(Dispatchers.Default) {
                    ModuleParser.parseMessagesToLessons(
                        chatId = chat.chatId,
                        rawMessages = allMessages,
                        existingLessonsById = existingLessons
                    )
                }

                val lessons = parsed.lessons
                val totalDuration = lessons.sumOf { it.durationSeconds }
                val completedCount = lessons.count { it.isCompleted }
                val watchedDuration = lessons.sumOf { lesson ->
                    if (lesson.isCompleted) lesson.durationSeconds
                    else (lesson.lastPositionMs / 1000L).coerceAtMost(lesson.durationSeconds)
                }

                val courseEntity = CourseEntity(
                    chatId = chat.chatId,
                    originalTelegramTitle = chat.title,
                    customTitle = existingCourse?.customTitle ?: chat.title,
                    customCoverUri = existingCourse?.customCoverUri ?: chat.avatarPath,
                    viewMode = existingCourse?.viewMode ?: CourseEntity.VIEW_MODE_MODULES,
                    dailyGoalMinutes = existingCourse?.dailyGoalMinutes ?: 0,
                    todayStudiedMinutes = existingCourse?.todayStudiedMinutes ?: 0,
                    todayStudiedEpochDay = existingCourse?.todayStudiedEpochDay ?: 0L,
                    totalDurationSeconds = totalDuration,
                    watchedDurationSeconds = watchedDuration,
                    totalLessons = lessons.size,
                    completedLessons = completedCount,
                    lastAccessedAt = System.currentTimeMillis()
                )

                courseDao.upsertCourse(courseEntity)
                if (lessons.isNotEmpty()) {
                    lessonDao.upsertLessons(lessons)
                }

                // Trigger lightweight thumbnail downloads only for imported course videos.
                parsed.thumbnailFileIds.forEach { thumbFileId ->
                    sendIgnoreResult(TdApi.DownloadFile(thumbFileId, 16, 0L, 0L, false))
                }

                _importProgress.value = ImportProgressState(
                    isImporting = false,
                    statusText = "${lessons.size} aulas importadas",
                    scannedMessages = allMessages.size,
                    foundVideos = lessons.size
                )
                lessons.size
            }.also { result ->
                if (result.isFailure) {
                    _importProgress.value = ImportProgressState()
                }
            }
        }

    suspend fun getFileInfo(fileId: Int): TdApi.File? {
        fileCache[fileId]?.let { return it }
        val result = sendSuspend(TdApi.GetFile(fileId))
        return if (result is TdApi.File) {
            fileCache[fileId] = result
            result
        } else {
            null
        }
    }

    fun getCachedFile(fileId: Int): TdApi.File? = fileCache[fileId]

    fun startStreamingDownload(fileId: Int, offset: Long = 0L) {
        val now = System.currentTimeMillis()
        val lastAt = lastDownloadSeekRequest[fileId] ?: 0L
        if (offset > 0L && now - lastAt < 350L) return
        lastDownloadSeekRequest[fileId] = now

        sendIgnoreResult(
            TdApi.DownloadFile(
                fileId,
                32,
                offset.coerceAtLeast(0L),
                0L,
                false
            )
        )
    }

    fun cancelDownload(fileId: Int) {
        sendIgnoreResult(TdApi.CancelDownloadFile(fileId, false))
    }

    suspend fun calculateCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        val videosDir = File(tdFilesDir, "videos")
        val tempDir = File(tdFilesDir, "temp")
        val documentsDir = File(tdFilesDir, "documents")
        directorySize(videosDir) + directorySize(tempDir) + directorySize(documentsDir)
    }

    suspend fun clearTdLibMediaCache(): Long = withContext(Dispatchers.IO) {
        val cleared = calculateCacheSizeBytes()
        listOf("videos", "temp", "documents").forEach { folder ->
            File(tdFilesDir, folder).deleteRecursively()
        }
        cleared
    }

    suspend fun logout() {
        withContext(Dispatchers.IO) {
            sendSuspend(TdApi.LogOut())
        }
    }

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun sendIgnoreResult(function: TdApi.Function<*>) {
        client?.send(function, { _ -> }, { _ -> })
    }

    private suspend fun sendSuspend(function: TdApi.Function<*>): TdApi.Object? {
        val currentClient = client ?: return null
        val deferred = CompletableDeferred<TdApi.Object?>()
        currentClient.send(
            function,
            { result -> deferred.complete(result) },
            { _ -> deferred.complete(null) }
        )
        return deferred.await()
    }
}
