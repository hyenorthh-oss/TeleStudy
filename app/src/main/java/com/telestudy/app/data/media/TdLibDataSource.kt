package com.telestudy.app.data.media

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.telestudy.app.data.telegram.TdLibStreamBridge
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import kotlin.math.min

@OptIn(UnstableApi::class)
class TdLibDataSource(
    private val tdLibManager: TdLibStreamBridge,
    private val chatId: Long,
    private val messageId: Long
) : BaseDataSource(/* isNetwork = */ true) {

    class Factory(
        private val tdLibManager: TdLibStreamBridge,
        private val chatId: Long,
        private val messageId: Long
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            TdLibDataSource(tdLibManager, chatId, messageId)
    }

    private var dataSpec: DataSpec? = null
    private var fileId: Int = 0
    private var totalSize: Long = 0L
    private var currentPosition: Long = 0L
    private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()

    @Volatile
    private var closed = false
    private var randomAccessFile: RandomAccessFile? = null
    private var currentPath: String? = null
    private var rafPosition: Long = -1L
    private var isFileCompleted: Boolean = false
    private var knownBufferedEnd: Long = 0L

    override fun open(dataSpec: DataSpec): Long {
        closed = false
        isFileCompleted = false
        knownBufferedEnd = 0L
        rafPosition = -1L
        this.dataSpec = dataSpec
        transferInitializing(dataSpec)

        val fallbackFileId = dataSpec.uri.getQueryParameter("fileId")?.toIntOrNull()
            ?: dataSpec.uri.lastPathSegment?.toIntOrNull()
            ?: 0
        currentPosition = dataSpec.position

        // Ultra-fast 0ms path: if file is already downloaded locally, skip TDLib GetMessage & polling.
        if (fallbackFileId != 0) {
            val fastCompletedPath = tdLibManager.getCompletedLocalPathFast(fallbackFileId)
            if (!fastCompletedPath.isNullOrBlank()) {
                val diskFile = File(fastCompletedPath)
                if (diskFile.exists()) {
                    val cachedFile = tdLibManager.getCachedFileFast(fallbackFileId)
                    fileId = fallbackFileId
                    totalSize = maxOf(cachedFile?.size ?: 0L, cachedFile?.expectedSize ?: 0L, diskFile.length())
                    if (totalSize > 0L && currentPosition > totalSize) {
                        throw EOFException("Posição solicitada ($currentPosition) excede tamanho ($totalSize)")
                    }
                    isFileCompleted = true
                    knownBufferedEnd = diskFile.length()
                    openRandomAccessFile(diskFile)
                    bytesRemaining = computeBytesRemaining(dataSpec)
                    transferStarted(dataSpec)
                    return bytesRemaining
                }
            }
        }

        val initialFile = tdLibManager.resolveFreshLessonFileSync(chatId, messageId, fallbackFileId)
            ?: throw IOException("Não foi possível resolver arquivo TDLib para chat=$chatId msg=$messageId")

        fileId = initialFile.id
        totalSize = maxOf(initialFile.size, initialFile.expectedSize)

        if (totalSize > 0L && currentPosition > totalSize) {
            throw EOFException("Posição solicitada ($currentPosition) excede tamanho ($totalSize)")
        }

        // Immediate ready check before triggering download or sleeping.
        val initialLocal = initialFile.local
        val initialPath = initialLocal?.path
        if (initialLocal?.isDownloadingCompleted == true && !initialPath.isNullOrBlank()) {
            val diskFile = File(initialPath)
            if (diskFile.exists()) {
                isFileCompleted = true
                totalSize = maxOf(totalSize, diskFile.length())
                knownBufferedEnd = diskFile.length()
                openRandomAccessFile(diskFile)
                bytesRemaining = computeBytesRemaining(dataSpec)
                transferStarted(dataSpec)
                return bytesRemaining
            }
        }

        tdLibManager.requestDownloadAtOffset(fileId, currentPosition, force = true)

        val deadlineMs = System.currentTimeMillis() + OPEN_TIMEOUT_MS
        var readyPath: String? = null

        while (!closed && !Thread.currentThread().isInterrupted) {
            val seqBefore = tdLibManager.currentFileUpdateSeq(fileId)
            val latestFile = tdLibManager.getFileSync(fileId)
            if (latestFile != null) {
                totalSize = maxOf(totalSize, latestFile.size, latestFile.expectedSize)
            }

            val path = latestFile?.local?.path
            val isCompleted = latestFile?.local?.isDownloadingCompleted == true
            val downloadedPrefix = if (isCompleted) {
                Long.MAX_VALUE
            } else {
                tdLibManager.getFileDownloadedPrefixSizeSync(fileId, currentPosition)
            }

            if (!path.isNullOrBlank()) {
                val diskFile = File(path)
                if (diskFile.exists() && (isCompleted || downloadedPrefix > 0L)) {
                    val diskLen = diskFile.length()
                    if (isCompleted) {
                        isFileCompleted = true
                        totalSize = maxOf(totalSize, diskLen)
                        knownBufferedEnd = diskLen
                    } else {
                        knownBufferedEnd = currentPosition + min(downloadedPrefix, (diskLen - currentPosition).coerceAtLeast(0L))
                    }
                    readyPath = path
                    break
                }
            }

            if (System.currentTimeMillis() > deadlineMs) {
                throw IOException("Timeout de 45s aguardando buffer inicial da TDLib (fileId=$fileId)")
            }

            tdLibManager.awaitFileUpdate(fileId, seqBefore, REACTIVE_WAIT_SLICE_MS)
        }

        if (closed || Thread.currentThread().isInterrupted) {
            throw InterruptedIOException("Abertura interrompida pelo usuário ou seek")
        }

        val resolvedPath = readyPath ?: throw IOException("Caminho local indisponível para fileId=$fileId")
        openRandomAccessFile(File(resolvedPath))
        bytesRemaining = computeBytesRemaining(dataSpec)
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        // Fast-path: read directly from already-verified contiguous range without JNI or stat() calls.
        val fastAvailable = if (isFileCompleted) {
            (knownBufferedEnd - currentPosition).coerceAtLeast(0L)
        } else if (currentPosition < knownBufferedEnd) {
            knownBufferedEnd - currentPosition
        } else {
            0L
        }

        if (fastAvailable > 0L) {
            val bytesRead = readFromRaf(buffer, offset, length, fastAvailable)
            if (bytesRead > 0) return bytesRead
        } else if (isFileCompleted) {
            return C.RESULT_END_OF_INPUT
        }

        val deadlineMs = System.currentTimeMillis() + READ_TIMEOUT_MS

        while (true) {
            checkInterrupted()

            val seqBefore = tdLibManager.currentFileUpdateSeq(fileId)
            val latestFile = tdLibManager.getFileSync(fileId)
            val completedNow = latestFile?.local?.isDownloadingCompleted == true
            val latestPath = latestFile?.local?.path
            if (latestFile != null) {
                totalSize = maxOf(totalSize, latestFile.size, latestFile.expectedSize)
            }

            if (!latestPath.isNullOrBlank() && latestPath != currentPath) {
                val nextFile = File(latestPath)
                if (nextFile.exists()) {
                    openRandomAccessFile(nextFile)
                }
            }

            val prefixSize = if (completedNow) {
                Long.MAX_VALUE
            } else {
                tdLibManager.getFileDownloadedPrefixSizeSync(fileId, currentPosition)
            }

            val diskFileLength = currentPath?.let { File(it).length() } ?: 0L
            val diskRemaining = (diskFileLength - currentPosition).coerceAtLeast(0L)
            val availableBytes = if (completedNow) {
                isFileCompleted = true
                totalSize = maxOf(totalSize, diskFileLength)
                knownBufferedEnd = diskFileLength
                diskRemaining
            } else {
                val avail = min(prefixSize, diskRemaining)
                knownBufferedEnd = currentPosition + avail
                avail
            }

            if (availableBytes <= 0L) {
                if (completedNow) {
                    return C.RESULT_END_OF_INPUT
                }
                if (System.currentTimeMillis() > deadlineMs) {
                    throw IOException("Timeout aguardando bytes em $currentPosition (fileId=$fileId)")
                }
                tdLibManager.requestDownloadAtOffset(fileId, currentPosition, force = false)
                tdLibManager.awaitFileUpdate(fileId, seqBefore, REACTIVE_WAIT_SLICE_MS)
                continue
            }

            val bytesRead = readFromRaf(buffer, offset, length, availableBytes)
            if (bytesRead <= 0) {
                if (completedNow) return C.RESULT_END_OF_INPUT
                knownBufferedEnd = currentPosition
                tdLibManager.awaitFileUpdate(fileId, seqBefore, REACTIVE_WAIT_SLICE_MS)
                continue
            }
            return bytesRead
        }
    }

    private fun readFromRaf(
        buffer: ByteArray,
        offset: Int,
        length: Int,
        availableBytes: Long
    ): Int {
        val raf = randomAccessFile ?: throw IOException("RandomAccessFile fechado")
        val remainingLimit = if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining
        } else {
            Long.MAX_VALUE
        }
        val toRead = minOf(length.toLong(), availableBytes, remainingLimit).toInt()
        if (toRead <= 0) {
            return C.RESULT_END_OF_INPUT
        }

        if (rafPosition != currentPosition) {
            raf.seek(currentPosition)
            rafPosition = currentPosition
        }
        val bytesRead = raf.read(buffer, offset, toRead)
        if (bytesRead > 0) {
            currentPosition += bytesRead
            rafPosition += bytesRead
            if (!isFileCompleted) {
                tdLibManager.requestDownloadAtOffset(fileId, currentPosition, force = false)
            }
            if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
                bytesRemaining = (bytesRemaining - bytesRead).coerceAtLeast(0L)
            }
            bytesTransferred(bytesRead)
        }
        return bytesRead
    }

    private fun computeBytesRemaining(dataSpec: DataSpec): Long = when {
        dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
        totalSize > 0L -> (totalSize - currentPosition).coerceAtLeast(0L)
        else -> C.LENGTH_UNSET.toLong()
    }

    private fun openRandomAccessFile(file: File) {
        try {
            randomAccessFile?.close()
        } catch (_: IOException) {
        }
        val reopened = RandomAccessFile(file, "r")
        reopened.seek(currentPosition)
        randomAccessFile = reopened
        rafPosition = currentPosition
        currentPath = file.absolutePath
    }

    private fun checkInterrupted() {
        if (closed || Thread.currentThread().isInterrupted) {
            throw InterruptedIOException("Playback seek or close interrupted")
        }
    }

    override fun getUri(): Uri? = dataSpec?.uri

    override fun close() {
        closed = true
        if (fileId != 0) {
            tdLibManager.signalFileWaiters(fileId)
        }
        try {
            randomAccessFile?.close()
        } catch (_: IOException) {
        } finally {
            randomAccessFile = null
            currentPath = null
            rafPosition = -1L
            isFileCompleted = false
            knownBufferedEnd = 0L
        }
        if (dataSpec != null) {
            dataSpec = null
            transferEnded()
        }
    }

    companion object {
        private const val REACTIVE_WAIT_SLICE_MS = 120L
        private const val OPEN_TIMEOUT_MS = 45_000L
        private const val READ_TIMEOUT_MS = 45_000L

        fun buildStreamUri(chatId: Long, messageId: Long, fileId: Int): Uri =
            Uri.Builder()
                .scheme("telestudy")
                .authority("tdstream")
                .appendPath(chatId.toString())
                .appendPath(messageId.toString())
                .appendQueryParameter("fileId", fileId.toString())
                .build()
    }
}
