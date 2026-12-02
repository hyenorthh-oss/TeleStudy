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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.InterruptedIOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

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

sealed interface VideoStreamPreparation {
    data class Buffering(
        val downloadedBytes: Long,
        val targetBytes: Long,
        val totalBytes: Long,
        val statusMessage: String
    ) : VideoStreamPreparation

    data class Ready(
        val fileId: Int,
        val localPath: String,
        val totalBytes: Long
    ) : VideoStreamPreparation

    data class Failed(
        val message: String
    ) : VideoStreamPreparation
}

interface TdLibStreamBridge {
    fun resolveFreshLessonFileSync(chatId: Long, messageId: Long, fallbackFileId: Int): TdApi.File?
    fun getFileSync(fileId: Int): TdApi.File?
    fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long
    fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean = false)

    fun getCachedFileFast(fileId: Int): TdApi.File? = null

    fun getCompletedLocalPathFast(fileId: Int): String? =
        getCachedFileFast(fileId)?.local?.takeIf {
            it.isDownloadingCompleted && !it.path.isNullOrBlank() && File(it.path).exists()
        }?.path

    fun currentFileUpdateSeq(fileId: Int): Long = 0L

    fun awaitFileUpdate(fileId: Int, observedSeq: Long, timeoutMs: Long) {
        if (timeoutMs <= 0L) return
        try {
            Thread.sleep(timeoutMs.coerceAtMost(25L))
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("Playback sleep interrupted")
        }
    }

    fun signalFileWaiters(fileId: Int) {}

    fun prefetchLessonHeader(chatId: Long, messageId: Long, fallbackFileId: Int) {}
}

class TdLibManager(
    private val context: Context,
    private val preferencesRepository: UserPreferencesRepository,
    private val courseDao: CourseDao,
    private val lessonDao: LessonDao
) : TdLibStreamBridge, OfflineDownloadGateway {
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
    private val resolvedMessageFileIds = ConcurrentHashMap<Long, Int>()
    private val fileWaiters = ConcurrentHashMap<Int, FileWaitMonitor>()
    private val _fileUpdates = MutableSharedFlow<TdApi.File>(extraBufferCapacity = 256)
    val fileUpdates: SharedFlow<TdApi.File> = _fileUpdates.asSharedFlow()
    override val fileUpdatesFlow: Flow<TdApi.File> get() = fileUpdates

    private val lastDownloadOffsetRequest = ConcurrentHashMap<Int, Pair<Long, Long>>()
    private val requestedThumbIds = ConcurrentHashMap.newKeySet<Int>()
    private val pendingThumbIds = ConcurrentHashMap.newKeySet<Int>()
    private val prefetchedLessonIds = ConcurrentHashMap.newKeySet<Long>()
    private val thumbnailQueue = Channel<Int>(Channel.UNLIMITED)

    private class FileWaitMonitor {
        val seq = AtomicLong(0L)

        fun signal() {
            synchronized(this) {
                seq.incrementAndGet()
                @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
                (this as Object).notifyAll()
            }
        }

        fun awaitChange(observedSeq: Long, timeoutMs: Long) {
            if (timeoutMs <= 0L || seq.get() != observedSeq) return
            synchronized(this) {
                if (seq.get() != observedSeq) return
                try {
                    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
                    (this as Object).wait(timeoutMs)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException("Playback wait interrupted")
                }
            }
        }
    }

    init {
        startThumbnailWorker()
    }

    private fun startThumbnailWorker() {
        scope.launch {
            for (thumbFileId in thumbnailQueue) {
                if (client == null) continue
                val cached = fileCache[thumbFileId]
                val local = cached?.local
                if (local != null && local.isDownloadingCompleted && local.path.isNotBlank()) {
                    pendingThumbIds.remove(thumbFileId)
                    lessonDao.updateThumbnailPathByFileId(thumbFileId, local.path)
                    continue
                }
                pendingThumbIds.add(thumbFileId)
                sendIgnoreResult(TdApi.DownloadFile(thumbFileId, 4, 0L, 0L, false))
            }
        }
    }

    fun requestThumbnail(thumbnailFileId: Int) {
        if (thumbnailFileId == 0 || client == null) return
        if (!requestedThumbIds.add(thumbnailFileId)) return
        pendingThumbIds.add(thumbnailFileId)
        thumbnailQueue.trySend(thumbnailFileId)
    }

    fun requestThumbnailsBatch(thumbnailFileIds: List<Int>) {
        if (client == null || thumbnailFileIds.isEmpty()) return
        for (thumbFileId in thumbnailFileIds) {
            if (thumbFileId != 0 && requestedThumbIds.add(thumbFileId)) {
                pendingThumbIds.add(thumbFileId)
                thumbnailQueue.trySend(thumbFileId)
            }
        }
    }

    fun startIfNeeded() {
        if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return
        if (client != null || !isInitializingClient.compareAndSet(false, true)) return
        scope.launch {
            try {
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
            } catch (err: UnsatisfiedLinkError) {
                _authState.value = TdAuthState.Error("Biblioteca nativa TDLib indisponível: ${err.message}")
            } finally {
                isInitializingClient.set(false)
            }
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
                fileWaiters[file.id]?.signal()
                _fileUpdates.tryEmit(file)
                val local = file.local
                if (local != null &&
                    local.isDownloadingCompleted &&
                    local.path.isNotBlank() &&
                    pendingThumbIds.remove(file.id)
                ) {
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

    override fun getCachedFileFast(fileId: Int): TdApi.File? = fileCache[fileId]

    override fun getCompletedLocalPathFast(fileId: Int): String? {
        if (fileId == 0) return null
        val cached = fileCache[fileId] ?: (sendBlocking(TdApi.GetFile(fileId), timeoutMs = 400L) as? TdApi.File)?.also {
            fileCache[it.id] = it
        }
        val local = cached?.local ?: return null
        if (!local.isDownloadingCompleted || local.path.isNullOrBlank()) return null
        return if (File(local.path).exists()) local.path else null
    }

    override fun currentFileUpdateSeq(fileId: Int): Long =
        fileWaiters.computeIfAbsent(fileId) { FileWaitMonitor() }.seq.get()

    override fun awaitFileUpdate(fileId: Int, observedSeq: Long, timeoutMs: Long) {
        fileWaiters.computeIfAbsent(fileId) { FileWaitMonitor() }.awaitChange(observedSeq, timeoutMs)
    }

    override fun signalFileWaiters(fileId: Int) {
        fileWaiters[fileId]?.signal()
    }

    override fun prefetchLessonHeader(chatId: Long, messageId: Long, fallbackFileId: Int) {
        prefetchLessonStart(chatId, messageId, fallbackFileId)
    }

    fun prefetchLessonStart(chatId: Long, messageId: Long, fileId: Int) {
        if (client == null || messageId == 0L) return
        if (!prefetchedLessonIds.add(messageId)) return
        scope.launch {
            val resolvedFile = resolveFreshLessonFile(chatId, messageId, fileId) ?: return@launch
            val local = resolvedFile.local
            if (local != null && local.isDownloadingCompleted && !local.path.isNullOrBlank()) {
                return@launch
            }
            val downloadedPrefix = getFileDownloadedPrefixSizeSync(resolvedFile.id, 0L)
            if (downloadedPrefix < PREFETCH_START_BYTES) {
                sendIgnoreResult(TdApi.DownloadFile(resolvedFile.id, 4, 0L, PREFETCH_START_BYTES, false))
            }
        }
    }

    override fun resolveFreshLessonFileSync(
        chatId: Long,
        messageId: Long,
        fallbackFileId: Int
    ): TdApi.File? {
        val candidateFileId = resolvedMessageFileIds[messageId] ?: fallbackFileId
        if (candidateFileId != 0) {
            val cached = fileCache[candidateFileId]
                ?: (sendBlocking(TdApi.GetFile(candidateFileId), timeoutMs = 400L) as? TdApi.File)?.also {
                    fileCache[it.id] = it
                }
            val cachedLocal = cached?.local
            val hasFastLocalData = cachedLocal != null && (
                (cachedLocal.isDownloadingCompleted && !cachedLocal.path.isNullOrBlank() && File(cachedLocal.path).exists()) ||
                    cachedLocal.downloadedPrefixSize > 0L
                )
            if (cached != null && hasFastLocalData) {
                resolvedMessageFileIds[messageId] = cached.id
                scope.launch {
                    val msgObj = sendSuspend(TdApi.GetMessage(chatId, messageId))
                    val fresh = extractVideoFileFromMessage(msgObj)
                    if (fresh != null) {
                        fileCache[fresh.id] = fresh
                        resolvedMessageFileIds[messageId] = fresh.id
                        val size = maxOf(fresh.size, fresh.expectedSize)
                        if (fresh.id != candidateFileId) {
                            lessonDao.updateFileMetadata(messageId, fresh.id, size)
                        }
                    }
                }
                return cached
            }
        }

        val messageObj = sendBlocking(TdApi.GetMessage(chatId, messageId))
        val freshFile = extractVideoFileFromMessage(messageObj)
        if (freshFile != null) {
            fileCache[freshFile.id] = freshFile
            resolvedMessageFileIds[messageId] = freshFile.id
            val size = maxOf(freshFile.size, freshFile.expectedSize)
            if (freshFile.id != fallbackFileId) {
                scope.launch {
                    lessonDao.updateFileMetadata(messageId, freshFile.id, size)
                }
            }
            return freshFile
        }
        return if (candidateFileId != 0) getFileSync(candidateFileId) else null
    }

    override fun getFileSync(fileId: Int): TdApi.File? {
        val result = sendBlocking(TdApi.GetFile(fileId)) as? TdApi.File
        if (result != null) {
            fileCache[result.id] = result
        }
        return result ?: fileCache[fileId]
    }

    override fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long {
        val result = sendBlocking(
            TdApi.GetFileDownloadedPrefixSize(fileId, offset.coerceAtLeast(0L))
        ) as? TdApi.FileDownloadedPrefixSize
        return result?.size ?: 0L
    }

    override fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean) {
        val safeOffset = offset.coerceAtLeast(0L)
        val now = System.currentTimeMillis()
        val previous = lastDownloadOffsetRequest[fileId]
        val movedEnough = previous == null ||
            safeOffset < previous.first ||
            (safeOffset - previous.first) > SLIDING_WINDOW_STEP_BYTES
        val elapsedEnough = previous == null || (now - previous.second) >= SLIDING_WINDOW_THROTTLE_MS
        if (!force && !movedEnough && !elapsedEnough) {
            return
        }
        lastDownloadOffsetRequest[fileId] = safeOffset to now
        sendIgnoreResult(TdApi.DownloadFile(fileId, 32, safeOffset, SLIDING_WINDOW_SIZE_BYTES, false))
    }

    override suspend fun resolveFreshLessonFile(
        chatId: Long,
        messageId: Long,
        fallbackFileId: Int
    ): TdApi.File? = withContext(Dispatchers.IO) {
        val candidateFileId = resolvedMessageFileIds[messageId] ?: fallbackFileId
        if (candidateFileId != 0) {
            val cached = fileCache[candidateFileId]
            val local = cached?.local
            if (cached != null && local != null && local.isDownloadingCompleted &&
                !local.path.isNullOrBlank() && File(local.path).exists()
            ) {
                resolvedMessageFileIds[messageId] = cached.id
                return@withContext cached
            }
        }
        val messageObj = sendSuspend(TdApi.GetMessage(chatId, messageId))
        val freshFile = extractVideoFileFromMessage(messageObj)
        if (freshFile != null) {
            fileCache[freshFile.id] = freshFile
            resolvedMessageFileIds[messageId] = freshFile.id
            val size = maxOf(freshFile.size, freshFile.expectedSize)
            if (freshFile.id != fallbackFileId) {
                lessonDao.updateFileMetadata(messageId, freshFile.id, size)
            }
            return@withContext freshFile
        }
        if (candidateFileId != 0) getFileInfo(candidateFileId) else null
    }

    fun downloadFullFileForFallback(
        chatId: Long,
        messageId: Long,
        fallbackFileId: Int
    ): Flow<VideoStreamPreparation> = channelFlow {
        if (client == null) {
            send(VideoStreamPreparation.Failed("Telegram não conectado. Conecte sua conta para reproduzir."))
            return@channelFlow
        }

        send(
            VideoStreamPreparation.Buffering(
                downloadedBytes = 0L,
                targetBytes = 1L,
                totalBytes = 0L,
                statusMessage = "Preparando arquivo de vídeo... 0%"
            )
        )

        val resolvedFile = resolveFreshLessonFile(chatId, messageId, fallbackFileId)
        if (resolvedFile == null) {
            send(VideoStreamPreparation.Failed("Não foi possível localizar o vídeo desta aula no Telegram."))
            return@channelFlow
        }

        val currentFileId = resolvedFile.id
        val totalSize = maxOf(resolvedFile.size, resolvedFile.expectedSize)

        fun completedPath(file: TdApi.File): String? {
            val local = file.local ?: return null
            if (!local.isDownloadingCompleted || local.path.isNullOrBlank()) return null
            val diskFile = File(local.path)
            return if (diskFile.exists()) local.path else null
        }

        completedPath(resolvedFile)?.let { readyPath ->
            send(VideoStreamPreparation.Ready(currentFileId, readyPath, totalSize))
            return@channelFlow
        }

        val downloadResult = sendSuspend(TdApi.DownloadFile(currentFileId, 32, 0L, 0L, false))
        if (downloadResult is TdApi.Error) {
            send(VideoStreamPreparation.Failed(downloadResult.message ?: "Erro ao baixar vídeo."))
            return@channelFlow
        }

        while (true) {
            val latest = (sendSuspend(TdApi.GetFile(currentFileId)) as? TdApi.File)
                ?: fileCache[currentFileId]
                ?: resolvedFile

            completedPath(latest)?.let { readyPath ->
                send(VideoStreamPreparation.Ready(currentFileId, readyPath, totalSize))
                return@channelFlow
            }

            val knownTotal = maxOf(totalSize, latest.size, latest.expectedSize).coerceAtLeast(1L)
            val downloaded = latest.local?.downloadedSize ?: 0L
            val percent = ((downloaded * 100L) / knownTotal).toInt().coerceIn(0, 99)

            send(
                VideoStreamPreparation.Buffering(
                    downloadedBytes = downloaded,
                    targetBytes = knownTotal,
                    totalBytes = knownTotal,
                    statusMessage = "Preparando arquivo de vídeo... $percent%"
                )
            )

            withTimeoutOrNull(450L) {
                fileUpdates.first { it.id == currentFileId }
            }
        }
    }

    override suspend fun getFileInfo(fileId: Int): TdApi.File? {
        fileCache[fileId]?.let { return it }
        val result = sendSuspend(TdApi.GetFile(fileId))
        return if (result is TdApi.File) {
            fileCache[fileId] = result
            result
        } else {
            null
        }
    }

    override suspend fun startPriorityDownload(fileId: Int, priority: Int): TdApi.File? {
        val result = sendSuspend(TdApi.DownloadFile(fileId, priority, 0L, 0L, false))
        return if (result is TdApi.File) {
            fileCache[result.id] = result
            result
        } else {
            null
        }
    }

    override suspend fun deleteFile(fileId: Int) {
        if (fileId == 0) return
        val existing = getFileInfo(fileId)
        val localPath = existing?.local?.path
        sendSuspend(TdApi.DeleteFile(fileId))
        fileCache.remove(fileId)
        if (!localPath.isNullOrBlank()) {
            runCatching { File(localPath).delete() }
        }
    }

    override suspend fun cancelDownload(fileId: Int) {
        if (fileId == 0) return
        sendSuspend(TdApi.CancelDownloadFile(fileId, false))
    }

    fun getCachedFile(fileId: Int): TdApi.File? = fileCache[fileId]

    suspend fun calculateCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        val videosDir = File(tdFilesDir, "videos")
        val tempDir = File(tdFilesDir, "temp")
        val documentsDir = File(tdFilesDir, "documents")
        directorySize(videosDir) + directorySize(tempDir) + directorySize(documentsDir)
    }

    suspend fun clearCompletedLessonsCache(completedFileIds: List<Int>): Int =
        withContext(Dispatchers.IO) {
            var deletedCount = 0
            for (fileId in completedFileIds) {
                if (fileId != 0) {
                    deleteFile(fileId)
                    deletedCount++
                }
            }
            deletedCount
        }

    suspend fun clearTdLibMediaCache(knownFileIds: List<Int> = emptyList()): Long =
        withContext(Dispatchers.IO) {
            val cleared = calculateCacheSizeBytes()
            for (fileId in knownFileIds) {
                if (fileId != 0) {
                    sendSuspend(TdApi.DeleteFile(fileId))
                    fileCache.remove(fileId)
                }
            }
            listOf("videos", "temp", "documents").forEach { folder ->
                File(tdFilesDir, folder).deleteRecursively()
            }
            requestedThumbIds.clear()
            pendingThumbIds.clear()
            resolvedMessageFileIds.clear()
            prefetchedLessonIds.clear()
            lastDownloadOffsetRequest.clear()
            fileWaiters.clear()
            cleared
        }

    companion object {
        private const val PREFETCH_START_BYTES = 1_572_864L
        private const val SLIDING_WINDOW_SIZE_BYTES = 3L * 1024L * 1024L
        private const val SLIDING_WINDOW_STEP_BYTES = 1_048_576L
        private const val SLIDING_WINDOW_THROTTLE_MS = 300L
    }

    suspend fun logout() {
        withContext(Dispatchers.IO) {
            sendSuspend(TdApi.LogOut())
        }
    }

    private fun extractVideoFileFromMessage(obj: TdApi.Object?): TdApi.File? {
        val msg = obj as? TdApi.Message ?: return null
        return when (val content = msg.content) {
            is TdApi.MessageVideo -> content.video?.video
            is TdApi.MessageDocument -> {
                val doc = content.document
                if (doc?.mimeType?.startsWith("video/", ignoreCase = true) == true) {
                    doc.document
                } else null
            }
            else -> null
        }
    }

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun sendIgnoreResult(function: TdApi.Function<*>) {
        client?.send(function, { _ -> }, { _ -> })
    }

    private fun sendBlocking(function: TdApi.Function<*>, timeoutMs: Long = 3_000L): TdApi.Object? {
        val currentClient = client ?: return null
        val latch = CountDownLatch(1)
        val resultRef = java.util.concurrent.atomic.AtomicReference<TdApi.Object?>(null)
        currentClient.send(
            function,
            { obj ->
                resultRef.set(obj)
                latch.countDown()
            },
            { _ ->
                latch.countDown()
            }
        )
        try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("TDLib request interrupted")
        }
        return resultRef.get()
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
