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

    override fun open(dataSpec: DataSpec): Long {
        closed = false
        this.dataSpec = dataSpec
        transferInitializing(dataSpec)

        val fallbackFileId = dataSpec.uri.getQueryParameter("fileId")?.toIntOrNull()
            ?: dataSpec.uri.lastPathSegment?.toIntOrNull()
            ?: 0

        val initialFile = tdLibManager.resolveFreshLessonFileSync(chatId, messageId, fallbackFileId)
            ?: throw IOException("Não foi possível resolver arquivo TDLib para chat=$chatId msg=$messageId")

        fileId = initialFile.id
        totalSize = maxOf(initialFile.size, initialFile.expectedSize)
        currentPosition = dataSpec.position

        if (totalSize > 0L && currentPosition > totalSize) {
            throw EOFException("Posição solicitada ($currentPosition) excede tamanho ($totalSize)")
        }

        tdLibManager.requestDownloadAtOffset(fileId, currentPosition, force = true)

        val deadlineMs = System.currentTimeMillis() + OPEN_TIMEOUT_MS
        var readyPath: String? = null

        while (!closed && !Thread.currentThread().isInterrupted) {
            val latestFile = tdLibManager.getFileSync(fileId)
            if (latestFile != null) {
                totalSize = maxOf(totalSize, latestFile.size, latestFile.expectedSize)
            }

            val path = latestFile?.local?.path
            val isCompleted = latestFile?.local?.isDownloadingCompleted == true
            val downloadedPrefix = tdLibManager.getFileDownloadedPrefixSizeSync(fileId, currentPosition)

            if (!path.isNullOrBlank()) {
                val diskFile = File(path)
                if (diskFile.exists() && (isCompleted || downloadedPrefix > 0L)) {
                    readyPath = path
                    break
                }
            }

            if (System.currentTimeMillis() > deadlineMs) {
                throw IOException("Timeout de 45s aguardando buffer inicial da TDLib (fileId=$fileId)")
            }

            sleepOrThrow(POLL_INTERVAL_MS)
        }

        if (closed || Thread.currentThread().isInterrupted) {
            throw InterruptedIOException("Abertura interrompida pelo usuário ou seek")
        }

        val resolvedPath = readyPath ?: throw IOException("Caminho local indisponível para fileId=$fileId")
        val raf = RandomAccessFile(File(resolvedPath), "r")
        raf.seek(currentPosition)
        randomAccessFile = raf
        currentPath = resolvedPath

        bytesRemaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            totalSize > 0L -> (totalSize - currentPosition).coerceAtLeast(0L)
            else -> C.LENGTH_UNSET.toLong()
        }

        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        val deadlineMs = System.currentTimeMillis() + READ_TIMEOUT_MS

        while (true) {
            checkInterrupted()

            val latestFile = tdLibManager.getFileSync(fileId)
            val isCompleted = latestFile?.local?.isDownloadingCompleted == true
            val latestPath = latestFile?.local?.path
            if (latestFile != null) {
                totalSize = maxOf(totalSize, latestFile.size, latestFile.expectedSize)
            }

            if (!latestPath.isNullOrBlank() && latestPath != currentPath) {
                val nextFile = File(latestPath)
                if (nextFile.exists()) {
                    reopenRandomAccessFile(nextFile)
                }
            }

            val prefixSize = if (isCompleted) {
                Long.MAX_VALUE
            } else {
                tdLibManager.getFileDownloadedPrefixSizeSync(fileId, currentPosition)
            }

            val diskFileLength = currentPath?.let { File(it).length() } ?: 0L
            val diskRemaining = (diskFileLength - currentPosition).coerceAtLeast(0L)
            val availableBytes = if (isCompleted) {
                diskRemaining
            } else {
                min(prefixSize, diskRemaining)
            }

            if (availableBytes <= 0L) {
                if (isCompleted) {
                    return C.RESULT_END_OF_INPUT
                }
                if (System.currentTimeMillis() > deadlineMs) {
                    throw IOException("Timeout aguardando bytes em $currentPosition (fileId=$fileId)")
                }
                tdLibManager.requestDownloadAtOffset(fileId, currentPosition, force = false)
                sleepOrThrow(POLL_INTERVAL_MS)
                continue
            }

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

            raf.seek(currentPosition)
            val bytesRead = raf.read(buffer, offset, toRead)
            if (bytesRead <= 0) {
                if (isCompleted) return C.RESULT_END_OF_INPUT
                sleepOrThrow(POLL_INTERVAL_MS)
                continue
            }

            currentPosition += bytesRead
            if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
                bytesRemaining = (bytesRemaining - bytesRead).coerceAtLeast(0L)
            }
            bytesTransferred(bytesRead)
            return bytesRead
        }
    }

    private fun reopenRandomAccessFile(file: File) {
        try {
            randomAccessFile?.close()
        } catch (_: IOException) {
        }
        val reopened = RandomAccessFile(file, "r")
        reopened.seek(currentPosition)
        randomAccessFile = reopened
        currentPath = file.absolutePath
    }

    private fun checkInterrupted() {
        if (closed || Thread.currentThread().isInterrupted) {
            throw InterruptedIOException("Playback seek or close interrupted")
        }
    }

    private fun sleepOrThrow(millis: Long) {
        try {
            Thread.sleep(millis)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("Playback sleep interrupted")
        }
    }

    override fun getUri(): Uri? = dataSpec?.uri

    override fun close() {
        closed = true
        try {
            randomAccessFile?.close()
        } catch (_: IOException) {
        } finally {
            randomAccessFile = null
            currentPath = null
        }
        if (dataSpec != null) {
            dataSpec = null
            transferEnded()
        }
    }

    companion object {
        private const val POLL_INTERVAL_MS = 25L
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
