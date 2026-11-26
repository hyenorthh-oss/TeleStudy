package com.telestudy.app

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.telestudy.app.data.media.TdLibDataSource
import com.telestudy.app.data.telegram.TdLibStreamBridge
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicInteger

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TdLibDataSourceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun openAndSeekReadsProgressiveBytesWithoutOutOfRange() {
        val totalBytes = ByteArray(4096) { idx -> (idx % 251).toByte() }
        val videoFile = tempFolder.newFile("progressive.mp4")
        // Simulate preallocated/partially written file up to 2048 bytes initially
        RandomAccessFile(videoFile, "rw").use { raf ->
            raf.setLength(4096L)
            raf.seek(0L)
            raf.write(totalBytes, 0, 2048)
        }

        val requestedOffsets = mutableListOf<Long>()
        val readCalls = AtomicInteger(0)

        val fakeBridge = object : TdLibStreamBridge {
            override fun resolveFreshLessonFileSync(
                chatId: Long,
                messageId: Long,
                fallbackFileId: Int
            ): TdApi.File = makeTdFile(9001, 4096L, videoFile.absolutePath, completed = false)

            override fun getFileSync(fileId: Int): TdApi.File =
                makeTdFile(fileId, 4096L, videoFile.absolutePath, completed = false)

            override fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long {
                val calls = readCalls.incrementAndGet()
                // After a couple polls for high offset, simulate TDLib finishing the chunk [1500..4096)
                if (offset >= 1500L && calls >= 3) {
                    RandomAccessFile(videoFile, "rw").use { raf ->
                        raf.seek(1500L)
                        raf.write(totalBytes, 1500, 4096 - 1500)
                    }
                    return 4096L - offset
                }
                return if (offset < 2048L) (2048L - offset) else 0L
            }

            override fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean) {
                requestedOffsets.add(offset)
            }
        }

        val dataSource = TdLibDataSource(fakeBridge, chatId = 10L, messageId = 20L)
        val uri = TdLibDataSource.buildStreamUri(10L, 20L, 9001)

        // 1. Open at offset 0 and read 512 bytes
        val len0 = dataSource.open(DataSpec.Builder().setUri(uri).setPosition(0L).build())
        assertEquals(4096L, len0)

        val buf0 = ByteArray(512)
        val read0 = dataSource.read(buf0, 0, buf0.size)
        assertEquals(512, read0)
        assertArrayEquals(totalBytes.copyOfRange(0, 512), buf0)
        dataSource.close()

        // 2. Seek directly to offset 1500 and read 1024 bytes across initially-unbuffered boundary
        val lenSeek = dataSource.open(DataSpec.Builder().setUri(uri).setPosition(1500L).build())
        assertEquals(4096L - 1500L, lenSeek)
        assertTrue(requestedOffsets.contains(1500L))

        val bufSeek = ByteArray(1024)
        var totalRead = 0
        while (totalRead < bufSeek.size) {
            val n = dataSource.read(bufSeek, totalRead, bufSeek.size - totalRead)
            if (n == C.RESULT_END_OF_INPUT) break
            totalRead += n
        }
        assertEquals(1024, totalRead)
        assertArrayEquals(totalBytes.copyOfRange(1500, 2524), bufSeek)
        dataSource.close()
    }

    @Test(expected = InterruptedIOException::class)
    fun readAbortsImmediatelyWhenClosedDuringWait() {
        val emptyFile = tempFolder.newFile("waiting.mp4")
        val fakeBridge = object : TdLibStreamBridge {
            override fun resolveFreshLessonFileSync(
                chatId: Long,
                messageId: Long,
                fallbackFileId: Int
            ): TdApi.File = makeTdFile(9002, 4096L, emptyFile.absolutePath, completed = false)

            override fun getFileSync(fileId: Int): TdApi.File =
                makeTdFile(fileId, 4096L, emptyFile.absolutePath, completed = false)

            override fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long =
                if (offset == 0L) 16L else 0L

            override fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean) {}
        }

        // Write 16 bytes so open() succeeds at position 0, then next read blocks waiting for bytes >= 16
        emptyFile.writeBytes(ByteArray(16) { 1 })

        val dataSource = TdLibDataSource(fakeBridge, chatId = 10L, messageId = 21L)
        val uri = TdLibDataSource.buildStreamUri(10L, 21L, 9002)
        dataSource.open(DataSpec.Builder().setUri(uri).setPosition(0L).build())

        val firstBuf = ByteArray(16)
        assertEquals(16, dataSource.read(firstBuf, 0, 16))

        val closerThread = Thread {
            Thread.sleep(60L)
            dataSource.close()
        }
        closerThread.start()

        // Should throw InterruptedIOException instead of hanging until timeout
        dataSource.read(ByteArray(64), 0, 64)
    }

    private fun makeTdFile(
        fileId: Int,
        size: Long,
        path: String,
        completed: Boolean
    ): TdApi.File {
        val local = TdApi.LocalFile(
            path,
            true,
            true,
            !completed,
            completed,
            0L,
            if (completed) size else 0L,
            if (completed) size else 0L
        )
        return TdApi.File(fileId, size, size, local, null)
    }
}
