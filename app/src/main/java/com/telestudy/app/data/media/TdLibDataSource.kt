package com.telestudy.app.data.media

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.telestudy.app.data.telegram.TdLibManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import java.io.EOFException
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.math.min

@OptIn(UnstableApi::class)
class TdLibDataSource(
    private val tdLibManager: TdLibManager
) : BaseDataSource(/* isNetwork = */ true) {

    class Factory(private val tdLibManager: TdLibManager) : DataSource.Factory {
        override fun createDataSource(): DataSource = TdLibDataSource(tdLibManager)
    }

    private var dataSpec: DataSpec? = null
    private var fileId: Int = 0
    private var totalSize: Long = C.LENGTH_UNSET.toLong()
    private var currentPosition: Long = 0L
    private var opened = false
    private var randomAccessFile: RandomAccessFile? = null
    private var openedFilePath: String? = null

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        transferInitializing(dataSpec)

        val uri = dataSpec.uri
        fileId = uri.lastPathSegment?.toIntOrNull()
            ?: throw IOException("Invalid TDLib fileId in URI: $uri")
        val hintSize = uri.getQueryParameter("size")?.toLongOrNull() ?: 0L

        val initialFile = tdLibManager.getCachedFile(fileId)
            ?: runBlocking { tdLibManager.getFileInfo(fileId) }

        val knownSize = initialFile?.expectedSize?.takeIf { it > 0L }
            ?: initialFile?.size?.takeIf { it > 0L }
            ?: hintSize

        totalSize = if (knownSize > 0L) knownSize else C.LENGTH_UNSET.toLong()
        currentPosition = dataSpec.position

        tdLibManager.startStreamingDownload(fileId, currentPosition)

        opened = true
        transferStarted(dataSpec)

        if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            return dataSpec.length
        }
        if (totalSize != C.LENGTH_UNSET.toLong()) {
            val remaining = totalSize - currentPosition
            if (remaining < 0L) throw EOFException()
            return remaining
        }
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (totalSize != C.LENGTH_UNSET.toLong() && currentPosition >= totalSize) {
            return C.RESULT_END_OF_INPUT
        }

        val deadlineMs = System.currentTimeMillis() + 30_000L
        while (opened) {
            if (Thread.currentThread().isInterrupted) {
                throw IOException("Interrupted while reading TDLib stream")
            }

            val tdFile = tdLibManager.getCachedFile(fileId)
                ?: runBlocking { tdLibManager.getFileInfo(fileId) }

            val local = tdFile?.local
            val localPath = local?.path
            if (local != null && !localPath.isNullOrBlank()) {
                val availableEnd = computeAvailableEnd(tdFile, local)
                if (availableEnd > currentPosition) {
                    val raf = ensureRandomAccessFile(localPath)
                    val diskLength = raf.length()
                    val safeEnd = min(availableEnd, diskLength)
                    if (safeEnd > currentPosition) {
                        val toRead = min(length.toLong(), safeEnd - currentPosition).toInt()
                        raf.seek(currentPosition)
                        val bytesRead = raf.read(buffer, offset, toRead)
                        if (bytesRead > 0) {
                            currentPosition += bytesRead
                            bytesTransferred(bytesRead)
                            return bytesRead
                        }
                    }
                } else if (local.isDownloadingCompleted) {
                    return C.RESULT_END_OF_INPUT
                } else if (currentPosition < local.downloadOffset ||
                    currentPosition >= local.downloadOffset + local.downloadedPrefixSize
                ) {
                    // Reprioritize TDLib download offset when seeking outside current contiguous range.
                    tdLibManager.startStreamingDownload(fileId, currentPosition)
                }
            }

            if (System.currentTimeMillis() > deadlineMs) {
                throw IOException("Timeout waiting for TDLib stream bytes at offset $currentPosition")
            }

            runBlocking {
                withTimeoutOrNull(250L) {
                    tdLibManager.fileUpdates.first { it.id == fileId }
                }
            }
        }
        return C.RESULT_END_OF_INPUT
    }

    private fun computeAvailableEnd(file: TdApi.File, local: TdApi.LocalFile): Long {
        val knownSize = file.expectedSize.takeIf { it > 0L } ?: file.size
        if (local.isDownloadingCompleted) {
            return if (knownSize > 0L) knownSize else Long.MAX_VALUE
        }
        val prefixEnd = local.downloadOffset + local.downloadedPrefixSize
        return if (currentPosition >= local.downloadOffset && currentPosition < prefixEnd) {
            prefixEnd
        } else {
            -1L
        }
    }

    private fun ensureRandomAccessFile(path: String): RandomAccessFile {
        val existing = randomAccessFile
        if (existing != null && openedFilePath == path) return existing
        existing?.close()
        return RandomAccessFile(path, "r").also {
            randomAccessFile = it
            openedFilePath = path
        }
    }

    override fun getUri(): Uri? = dataSpec?.uri

    override fun close() {
        opened = false
        try {
            randomAccessFile?.close()
        } catch (_: IOException) {
        } finally {
            randomAccessFile = null
            openedFilePath = null
        }
        if (dataSpec != null) {
            dataSpec = null
            transferEnded()
        }
    }

    companion object {
        fun buildStreamUri(fileId: Int, fileSize: Long): Uri =
            Uri.Builder()
                .scheme("telestudy")
                .authority("tdfile")
                .appendPath(fileId.toString())
                .appendQueryParameter("size", fileSize.toString())
                .build()
    }
}
