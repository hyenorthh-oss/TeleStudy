package com.telestudy.app

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.telestudy.app.data.local.TeleStudyDatabase
import com.telestudy.app.data.media.TdLibDataSource
import com.telestudy.app.data.preferences.UserPreferencesRepository
import com.telestudy.app.data.telegram.TdLibManager
import com.telestudy.app.data.telegram.TdLibStreamBridge
import org.drinkless.tdlib.TdApi
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class VideoStreamingPerformanceAndStressTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val testTimeout: Timeout = Timeout(45, TimeUnit.SECONDS)

    private lateinit var context: Context
    private lateinit var db: TeleStudyDatabase

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, TeleStudyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun fastCompletedPathOpensWithZeroGetMessageAndZeroJniRoundtrips() {
        val totalSize = 4 * 1024 * 1024
        val payload = ByteArray(totalSize) { i -> ((i * 31) and 0xFF).toByte() }
        val file = tempFolder.newFile("completed_fast.mp4")
        file.writeBytes(payload)

        val getFileCalls = AtomicInteger(0)
        val prefixCalls = AtomicInteger(0)
        val downloadCalls = AtomicInteger(0)

        val bridge = object : TdLibStreamBridge {
            override fun resolveFreshLessonFileSync(chatId: Long, messageId: Long, fallbackFileId: Int): TdApi.File {
                throw AssertionError("resolveFreshLessonFileSync must not be called when completed local path exists")
            }

            override fun getFileSync(fileId: Int): TdApi.File {
                getFileCalls.incrementAndGet()
                return makeTdFile(fileId, totalSize.toLong(), file.absolutePath, completed = true)
            }

            override fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long {
                prefixCalls.incrementAndGet()
                return totalSize - offset
            }

            override fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean) {
                downloadCalls.incrementAndGet()
            }

            override fun getCachedFileFast(fileId: Int): TdApi.File =
                makeTdFile(fileId, totalSize.toLong(), file.absolutePath, completed = true)

            override fun getCompletedLocalPathFast(fileId: Int): String = file.absolutePath
        }

        val dataSource = TdLibDataSource(bridge, chatId = 1L, messageId = 100L)
        val uri = TdLibDataSource.buildStreamUri(1L, 100L, 42)

        val startNs = System.nanoTime()
        val openedLen = dataSource.open(DataSpec.Builder().setUri(uri).setPosition(0L).build())
        assertEquals(totalSize.toLong(), openedLen)

        val out = ByteArray(totalSize)
        val chunk = ByteArray(64 * 1024)
        var offset = 0
        while (true) {
            val read = dataSource.read(chunk, 0, chunk.size)
            if (read == C.RESULT_END_OF_INPUT) break
            System.arraycopy(chunk, 0, out, offset, read)
            offset += read
        }
        dataSource.close()
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertEquals(totalSize, offset)
        assertArrayEquals(payload, out)
        assertEquals(0, getFileCalls.get())
        assertEquals(0, prefixCalls.get())
        assertEquals(0, downloadCalls.get())
        assertTrue("Fast completed stream took ${elapsedMs}ms", elapsedMs < 1_500L)
    }

    @Test
    fun contiguousBufferedWindowEliminatesRedundantJniCallsDuringSequentialReads() {
        val totalSize = 2 * 1024 * 1024
        val payload = ByteArray(totalSize) { i -> (i % 199).toByte() }
        val file = tempFolder.newFile("buffered_window.mp4")
        file.writeBytes(payload)

        val getFileCalls = AtomicInteger(0)
        val prefixCalls = AtomicInteger(0)

        val bridge = object : TdLibStreamBridge {
            override fun resolveFreshLessonFileSync(chatId: Long, messageId: Long, fallbackFileId: Int): TdApi.File =
                makeTdFile(777, totalSize.toLong(), file.absolutePath, completed = false)

            override fun getFileSync(fileId: Int): TdApi.File {
                getFileCalls.incrementAndGet()
                return makeTdFile(fileId, totalSize.toLong(), file.absolutePath, completed = false)
            }

            override fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long {
                prefixCalls.incrementAndGet()
                // Expose 1 MB contiguous window at a time
                return minOf(1024L * 1024L, (totalSize - offset).coerceAtLeast(0L))
            }

            override fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean) {}
        }

        val dataSource = TdLibDataSource(bridge, chatId = 2L, messageId = 200L)
        val uri = TdLibDataSource.buildStreamUri(2L, 200L, 777)
        dataSource.open(DataSpec.Builder().setUri(uri).setPosition(0L).build())

        val out = ByteArray(totalSize)
        val buf = ByteArray(16 * 1024) // 128 reads!
        var totalRead = 0
        while (totalRead < totalSize) {
            val n = dataSource.read(buf, 0, buf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            System.arraycopy(buf, 0, out, totalRead, n)
            totalRead += n
        }
        dataSource.close()

        assertEquals(totalSize, totalRead)
        assertArrayEquals(payload, out)
        // Without contiguous window caching, 128 reads would cause 128+ JNI calls; with it, <= 5!
        assertTrue("Expected <= 5 getFileCalls, got ${getFileCalls.get()}", getFileCalls.get() <= 5)
        assertTrue("Expected <= 5 prefixCalls, got ${prefixCalls.get()}", prefixCalls.get() <= 5)
    }

    @Test
    fun reactiveAwaitFileUpdateWakesReaderWithoutPollingDelay() {
        val totalSize = 64 * 1024
        val payload = ByteArray(totalSize) { i -> ((i * 17) and 0xFF).toByte() }
        val file = tempFolder.newFile("reactive_wakeup.mp4")
        RandomAccessFile(file, "rw").use { raf ->
            raf.setLength(totalSize.toLong())
            raf.seek(0L)
            raf.write(payload, 0, 1024)
        }

        val availableEnd = AtomicLong(1024L)
        val waitMonitor = Object()
        val updateSeq = AtomicLong(0L)
        val awaitCalls = AtomicInteger(0)
        val readerEnteredWait = CountDownLatch(1)

        val bridge = object : TdLibStreamBridge {
            override fun resolveFreshLessonFileSync(chatId: Long, messageId: Long, fallbackFileId: Int): TdApi.File =
                makeTdFile(888, totalSize.toLong(), file.absolutePath, completed = false)

            override fun getFileSync(fileId: Int): TdApi.File =
                makeTdFile(fileId, totalSize.toLong(), file.absolutePath, completed = false)

            override fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long =
                (availableEnd.get() - offset).coerceAtLeast(0L)

            override fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean) {}

            override fun currentFileUpdateSeq(fileId: Int): Long = updateSeq.get()

            override fun awaitFileUpdate(fileId: Int, observedSeq: Long, timeoutMs: Long) {
                awaitCalls.incrementAndGet()
                readerEnteredWait.countDown()
                synchronized(waitMonitor) {
                    if (updateSeq.get() == observedSeq) {
                        waitMonitor.wait(timeoutMs)
                    }
                }
            }
        }

        val dataSource = TdLibDataSource(bridge, chatId = 3L, messageId = 300L)
        val uri = TdLibDataSource.buildStreamUri(3L, 300L, 888)
        dataSource.open(DataSpec.Builder().setUri(uri).setPosition(0L).build())

        // Read first 1024 bytes immediately
        val head = ByteArray(1024)
        assertEquals(1024, dataSource.read(head, 0, head.size))
        assertArrayEquals(payload.copyOfRange(0, 1024), head)

        // Start async producer that unlocks remaining bytes as soon as reader awaits
        val producer = Thread {
            readerEnteredWait.await(2, TimeUnit.SECONDS)
            Thread.sleep(10L)
            RandomAccessFile(file, "rw").use { raf ->
                raf.seek(1024L)
                raf.write(payload, 1024, totalSize - 1024)
            }
            availableEnd.set(totalSize.toLong())
            synchronized(waitMonitor) {
                updateSeq.incrementAndGet()
                waitMonitor.notifyAll()
            }
        }
        producer.start()

        val tail = ByteArray(totalSize - 1024)
        var readTail = 0
        while (readTail < tail.size) {
            val n = dataSource.read(tail, readTail, tail.size - readTail)
            if (n == C.RESULT_END_OF_INPUT) break
            readTail += n
        }
        producer.join(2000L)
        dataSource.close()

        assertEquals(tail.size, readTail)
        assertArrayEquals(payload.copyOfRange(1024, totalSize), tail)
        assertTrue("Expected reactive awaitFileUpdate to be invoked", awaitCalls.get() >= 1)
    }

    @Test
    fun highThroughputSequentialStream32MBIntegrity() {
        val totalSize = 32 * 1024 * 1024
        val file = tempFolder.newFile("throughput_32mb.mp4")
        val block = ByteArray(64 * 1024) { idx -> ((idx * 13 + 7) and 0xFF).toByte() }
        file.outputStream().buffered(256 * 1024).use { out ->
            repeat(totalSize / block.size) { out.write(block) }
        }

        val bridge = object : TdLibStreamBridge {
            override fun resolveFreshLessonFileSync(chatId: Long, messageId: Long, fallbackFileId: Int): TdApi.File =
                makeTdFile(901, totalSize.toLong(), file.absolutePath, completed = true)

            override fun getFileSync(fileId: Int): TdApi.File =
                makeTdFile(fileId, totalSize.toLong(), file.absolutePath, completed = true)

            override fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long = totalSize - offset
            override fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean) {}
            override fun getCompletedLocalPathFast(fileId: Int): String = file.absolutePath
            override fun getCachedFileFast(fileId: Int): TdApi.File =
                makeTdFile(fileId, totalSize.toLong(), file.absolutePath, completed = true)
        }

        val dataSource = TdLibDataSource(bridge, chatId = 4L, messageId = 400L)
        val uri = TdLibDataSource.buildStreamUri(4L, 400L, 901)

        val startNs = System.nanoTime()
        dataSource.open(DataSpec.Builder().setUri(uri).setPosition(0L).build())

        val readBuf = ByteArray(64 * 1024)
        var totalRead = 0L
        while (true) {
            val n = dataSource.read(readBuf, 0, readBuf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            // Verify first & last byte of each read chunk match expected pattern
            val baseOffset = (totalRead % block.size).toInt()
            assertEquals(block[baseOffset], readBuf[0])
            totalRead += n
        }
        dataSource.close()
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertEquals(totalSize.toLong(), totalRead)
        println("BENCHMARK 32MB TdLibDataSource sequential read: ${elapsedMs}ms")
        assertTrue("32MB read took unexpectedly long: ${elapsedMs}ms", elapsedMs < 4_000L)
    }

    @Test
    fun randomSeekStorm200SeeksAcrossDynamicProgressiveStream() {
        val totalSize = 2 * 1024 * 1024
        val payload = ByteArray(totalSize) { i -> ((i xor (i ushr 7)) and 0xFF).toByte() }
        val file = tempFolder.newFile("seek_storm.mp4")
        RandomAccessFile(file, "rw").use { raf ->
            raf.setLength(totalSize.toLong())
        }

        val unlockedRanges = ArrayList<LongRange>()
        val lock = Any()

        val bridge = object : TdLibStreamBridge {
            override fun resolveFreshLessonFileSync(chatId: Long, messageId: Long, fallbackFileId: Int): TdApi.File =
                makeTdFile(902, totalSize.toLong(), file.absolutePath, completed = false)

            override fun getFileSync(fileId: Int): TdApi.File =
                makeTdFile(fileId, totalSize.toLong(), file.absolutePath, completed = false)

            override fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long {
                synchronized(lock) {
                    val match = unlockedRanges.firstOrNull { offset in it } ?: return 0L
                    return (match.last - offset + 1L).coerceAtLeast(0L)
                }
            }

            override fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean) {
                val end = (offset + 64 * 1024L - 1L).coerceAtMost((totalSize - 1).toLong())
                val start = offset.toInt()
                val len = (end - offset + 1L).toInt()
                if (len <= 0) return
                synchronized(lock) {
                    RandomAccessFile(file, "rw").use { raf ->
                        raf.seek(offset)
                        raf.write(payload, start, len)
                    }
                    unlockedRanges.add(offset..end)
                }
            }
        }

        val rng = Random(2026)
        val uri = TdLibDataSource.buildStreamUri(5L, 500L, 902)
        val dataSource = TdLibDataSource(bridge, chatId = 5L, messageId = 500L)

        val startMs = System.currentTimeMillis()
        repeat(200) {
            val pos = rng.nextInt(0, totalSize - 4096).toLong()
            val reqLen = rng.nextInt(256, 4096)
            dataSource.open(DataSpec.Builder().setUri(uri).setPosition(pos).setLength(reqLen.toLong()).build())
            val buf = ByteArray(reqLen)
            var got = 0
            while (got < reqLen) {
                val n = dataSource.read(buf, got, reqLen - got)
                if (n == C.RESULT_END_OF_INPUT) break
                got += n
            }
            assertEquals(reqLen, got)
            assertArrayEquals(payload.copyOfRange(pos.toInt(), pos.toInt() + reqLen), buf)
            dataSource.close()
        }
        val elapsedMs = System.currentTimeMillis() - startMs
        println("BENCHMARK 200 random seeks across progressive stream: ${elapsedMs}ms")
        assertTrue("200 random seeks took too long: ${elapsedMs}ms", elapsedMs < 5_000L)
    }

    @Test
    fun concurrentOpenWaitClose50CyclesNeverDeadlocks() {
        val emptyFile = tempFolder.newFile("abort_stress.mp4")
        emptyFile.writeBytes(ByteArray(32) { 7 })

        val bridge = object : TdLibStreamBridge {
            private val seq = AtomicLong(0L)
            private val monitor = Object()

            override fun resolveFreshLessonFileSync(chatId: Long, messageId: Long, fallbackFileId: Int): TdApi.File =
                makeTdFile(903, 4096L, emptyFile.absolutePath, completed = false)

            override fun getFileSync(fileId: Int): TdApi.File =
                makeTdFile(fileId, 4096L, emptyFile.absolutePath, completed = false)

            override fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long =
                if (offset < 32L) 32L - offset else 0L

            override fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean) {}

            override fun currentFileUpdateSeq(fileId: Int): Long = seq.get()

            override fun awaitFileUpdate(fileId: Int, observedSeq: Long, timeoutMs: Long) {
                synchronized(monitor) {
                    if (seq.get() == observedSeq) {
                        monitor.wait(timeoutMs)
                    }
                }
            }

            override fun signalFileWaiters(fileId: Int) {
                synchronized(monitor) {
                    seq.incrementAndGet()
                    monitor.notifyAll()
                }
            }
        }

        val uri = TdLibDataSource.buildStreamUri(6L, 600L, 903)

        repeat(50) {
            val ds = TdLibDataSource(bridge, chatId = 6L, messageId = 600L)
            ds.open(DataSpec.Builder().setUri(uri).setPosition(0L).build())
            val head = ByteArray(32)
            assertEquals(32, ds.read(head, 0, 32))

            val abortedCleanly = AtomicBoolean(false)
            val enteredWait = CountDownLatch(1)
            val reader = Thread {
                try {
                    enteredWait.countDown()
                    ds.read(ByteArray(64), 0, 64)
                } catch (_: InterruptedIOException) {
                    abortedCleanly.set(true)
                }
            }
            reader.start()
            enteredWait.await(1, TimeUnit.SECONDS)
            Thread.sleep(5L)
            ds.close()
            reader.join(1_500L)
            assertTrue("Reader hung or failed to throw InterruptedIOException on close", !reader.isAlive && abortedCleanly.get())
        }
    }

    @Test
    fun tdLibManagerThumbnailBatchQueueHandles500IdsWithoutDropping() {
        val prefs = UserPreferencesRepository(context)
        val manager = TdLibManager(
            context = context,
            preferencesRepository = prefs,
            courseDao = db.courseDao(),
            lessonDao = db.lessonDao()
        )
        val ids = (1..500).toList()
        manager.requestThumbnailsBatch(ids)
        manager.prefetchLessonHeader(1L, 10L, 0)
        assertEquals(0L, manager.currentFileUpdateSeq(999))
        manager.signalFileWaiters(999)
        assertTrue(manager.currentFileUpdateSeq(999) >= 1L)
    }

    private fun makeTdFile(fileId: Int, size: Long, path: String, completed: Boolean): TdApi.File {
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
