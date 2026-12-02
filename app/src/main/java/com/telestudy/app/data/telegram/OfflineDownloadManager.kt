package com.telestudy.app.data.telegram

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import java.io.File

enum class OfflineStatus {
    NONE,
    QUEUED,
    DOWNLOADING,
    DOWNLOADED
}

@Immutable
data class OfflineDownloadState(
    val messageId: Long,
    val fileId: Int,
    val status: OfflineStatus = OfflineStatus.NONE,
    val progress: Float = 0f,
    val localPath: String? = null
)

data class OfflineDownloadRequest(
    val chatId: Long,
    val messageId: Long,
    val fileId: Int
)

interface OfflineDownloadGateway {
    val fileUpdatesFlow: kotlinx.coroutines.flow.Flow<TdApi.File>
    suspend fun resolveFreshLessonFile(chatId: Long, messageId: Long, fallbackFileId: Int): TdApi.File?
    suspend fun startPriorityDownload(fileId: Int, priority: Int): TdApi.File?
    suspend fun getFileInfo(fileId: Int): TdApi.File?
    suspend fun deleteFile(fileId: Int)
    suspend fun cancelDownload(fileId: Int)
}

class OfflineDownloadManager(
    private val gateway: OfflineDownloadGateway
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<OfflineDownloadRequest>(Channel.UNLIMITED)

    private val _states = MutableStateFlow<Map<Long, OfflineDownloadState>>(emptyMap())
    val states: StateFlow<Map<Long, OfflineDownloadState>> = _states.asStateFlow()

    @Volatile
    private var activeMessageId: Long? = null

    init {
        startSequentialWorker()
    }

    private fun startSequentialWorker() {
        scope.launch {
            for (request in queue) {
                val currentState = _states.value[request.messageId]
                if (currentState == null || currentState.status == OfflineStatus.NONE) {
                    continue
                }
                activeMessageId = request.messageId
                processSingleDownload(request)
                activeMessageId = null
            }
        }
    }

    fun enqueueLesson(chatId: Long, messageId: Long, fileId: Int) {
        enqueueBatch(listOf(OfflineDownloadRequest(chatId, messageId, fileId)))
    }

    fun enqueueBatch(requests: List<OfflineDownloadRequest>) {
        if (requests.isEmpty()) return
        val toEnqueue = ArrayList<OfflineDownloadRequest>(requests.size)
        _states.update { current ->
            val next = current.toMutableMap()
            for (req in requests) {
                val existing = next[req.messageId]
                if (existing?.status == OfflineStatus.DOWNLOADED ||
                    existing?.status == OfflineStatus.DOWNLOADING ||
                    existing?.status == OfflineStatus.QUEUED
                ) {
                    continue
                }
                next[req.messageId] = OfflineDownloadState(
                    messageId = req.messageId,
                    fileId = req.fileId,
                    status = OfflineStatus.QUEUED,
                    progress = 0f
                )
                toEnqueue.add(req)
            }
            next
        }
        for (req in toEnqueue) {
            queue.trySend(req)
        }
    }

    fun refreshExistingStatus(messageId: Long, fileId: Int) {
        if (fileId == 0) return
        if (_states.value.containsKey(messageId)) return
        scope.launch {
            val file = gateway.getFileInfo(fileId) ?: return@launch
            val local = file.local
            if (local != null && local.isDownloadingCompleted && !local.path.isNullOrBlank() && File(local.path).exists()) {
                _states.update { current ->
                    current + (messageId to OfflineDownloadState(
                        messageId = messageId,
                        fileId = file.id,
                        status = OfflineStatus.DOWNLOADED,
                        progress = 1f,
                        localPath = local.path
                    ))
                }
            }
        }
    }

    fun refreshExistingStatusesBatch(lessons: List<Pair<Long, Int>>) {
        if (lessons.isEmpty()) return
        val currentMap = _states.value
        val pending = lessons.filter { (msgId, fId) -> fId != 0 && !currentMap.containsKey(msgId) }
        if (pending.isEmpty()) return

        scope.launch {
            val discovered = HashMap<Long, OfflineDownloadState>()
            for ((msgId, fId) in pending) {
                val file = gateway.getFileInfo(fId) ?: continue
                val local = file.local
                if (local != null && local.isDownloadingCompleted && !local.path.isNullOrBlank() && File(local.path).exists()) {
                    discovered[msgId] = OfflineDownloadState(
                        messageId = msgId,
                        fileId = file.id,
                        status = OfflineStatus.DOWNLOADED,
                        progress = 1f,
                        localPath = local.path
                    )
                }
            }
            if (discovered.isNotEmpty()) {
                _states.update { current ->
                    val next = current.toMutableMap()
                    for ((msgId, state) in discovered) {
                        if (!next.containsKey(msgId)) {
                            next[msgId] = state
                        }
                    }
                    next
                }
            }
        }
    }

    fun removeOfflineOrCancel(messageId: Long, fileId: Int) {
        scope.launch {
            val existingFileId = _states.value[messageId]?.fileId ?: fileId
            val existingPath = _states.value[messageId]?.localPath
            if (activeMessageId == messageId) {
                activeMessageId = null
            }
            _states.update { current -> current - messageId }
            if (existingFileId != 0) {
                gateway.cancelDownload(existingFileId)
                gateway.deleteFile(existingFileId)
            }
            if (!existingPath.isNullOrBlank()) {
                runCatching { File(existingPath).delete() }
            }
        }
    }

    fun clearAllStates() {
        _states.value = emptyMap()
    }

    fun clearStatesForMessageIds(messageIds: Set<Long>) {
        if (messageIds.isEmpty()) return
        _states.update { current -> current - messageIds }
    }

    private suspend fun processSingleDownload(request: OfflineDownloadRequest) {
        val resolved = gateway.resolveFreshLessonFile(
            chatId = request.chatId,
            messageId = request.messageId,
            fallbackFileId = request.fileId
        )
        if (resolved == null) {
            _states.update { it - request.messageId }
            return
        }

        val currentFileId = resolved.id
        val local = resolved.local
        if (local != null && local.isDownloadingCompleted && !local.path.isNullOrBlank() && File(local.path).exists()) {
            _states.update { current ->
                current + (request.messageId to OfflineDownloadState(
                    messageId = request.messageId,
                    fileId = currentFileId,
                    status = OfflineStatus.DOWNLOADED,
                    progress = 1f,
                    localPath = local.path
                ))
            }
            return
        }

        _states.update { current ->
            current + (request.messageId to OfflineDownloadState(
                messageId = request.messageId,
                fileId = currentFileId,
                status = OfflineStatus.DOWNLOADING,
                progress = 0f
            ))
        }

        val started = gateway.startPriorityDownload(currentFileId, priority = 16)
        if (started?.local?.isDownloadingCompleted == true && !started.local?.path.isNullOrBlank()) {
            _states.update { current ->
                current + (request.messageId to OfflineDownloadState(
                    messageId = request.messageId,
                    fileId = currentFileId,
                    status = OfflineStatus.DOWNLOADED,
                    progress = 1f,
                    localPath = started.local?.path
                ))
            }
            return
        }

        val expectedSize = maxOf(resolved.size, resolved.expectedSize).coerceAtLeast(1L)
        while (_states.value[request.messageId]?.status == OfflineStatus.DOWNLOADING) {
            val update = withTimeoutOrNull(800L) {
                gateway.fileUpdatesFlow.first { it.id == currentFileId }
            } ?: gateway.getFileInfo(currentFileId)

            if (update != null) {
                val uLocal = update.local
                val total = maxOf(expectedSize, update.size, update.expectedSize).coerceAtLeast(1L)
                if (uLocal != null && uLocal.isDownloadingCompleted && !uLocal.path.isNullOrBlank()) {
                    _states.update { current ->
                        current + (request.messageId to OfflineDownloadState(
                            messageId = request.messageId,
                            fileId = currentFileId,
                            status = OfflineStatus.DOWNLOADED,
                            progress = 1f,
                            localPath = uLocal.path
                        ))
                    }
                    return
                }
                val downloaded = uLocal?.downloadedSize ?: 0L
                val frac = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 0.99f)
                _states.update { current ->
                    val existing = current[request.messageId] ?: return@update current
                    if (existing.status != OfflineStatus.DOWNLOADING) return@update current
                    current + (request.messageId to existing.copy(progress = frac))
                }
            }
        }
    }
}
