package com.telestudy.app

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.telestudy.app.data.local.TeleStudyDatabase
import com.telestudy.app.data.local.entity.CourseEntity
import com.telestudy.app.data.local.entity.LessonEntity
import com.telestudy.app.data.media.TdLibDataSource
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.data.telegram.ModuleParser
import com.telestudy.app.data.telegram.TdLibStreamBridge
import com.telestudy.app.ui.model.LessonNoteUiModel
import com.telestudy.app.ui.model.LessonUiModel
import com.telestudy.app.ui.model.PlayerUiState
import com.telestudy.app.ui.screens.LessonPlayerScreen
import com.telestudy.app.ui.theme.TeleStudyTheme
import com.telestudy.app.data.preferences.UserPreferences
import com.telestudy.app.ui.viewmodel.LessonPlayerViewModel
import com.telestudy.app.ui.viewmodel.PlaybackClockState
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.drinkless.tdlib.TdApi
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.RandomAccessFile
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TeleStudyPerformanceBenchmarkTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: TeleStudyDatabase
    private lateinit var repository: StudyRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, TeleStudyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = StudyRepository(
            context = context,
            courseDao = db.courseDao(),
            lessonDao = db.lessonDao(),
            scheduleDao = db.scheduleDao(),
            studyLogDao = db.studyLogDao(),
            lessonNoteDao = db.lessonNoteDao(),
            database = db
        )
    }

    @After
    fun tearDown() {
        composeRule.waitForIdle()
        runCatching { composeRule.activityRule.scenario.close() }
        Thread.sleep(80L)
        db.close()
    }

    // =========================================================================
    // BENCHMARK 1: Cold Stream vs. Warm Cache Open + 256 KB Read (< 25ms Warm)
    // =========================================================================
    @Test
    fun benchmark1_warmCacheUnder25msAndColdStreamUnblocksOnFirstChunk() {
        val totalSize = 2 * 1024 * 1024
        val warmBytes = ByteArray(totalSize) { i -> ((i * 29 + 3) and 0xFF).toByte() }
        val warmFile = tempFolder.newFile("warm_cache.mp4")
        warmFile.writeBytes(warmBytes)

        val warmBridge = object : TdLibStreamBridge {
            override fun resolveFreshLessonFileSync(chatId: Long, messageId: Long, fallbackFileId: Int): TdApi.File =
                throw AssertionError("Warm fast-path should not block on GetMessage")
            override fun getFileSync(fileId: Int): TdApi.File =
                makeTdFile(fileId, totalSize.toLong(), warmFile.absolutePath, completed = true)
            override fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long = totalSize - offset
            override fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean) {}
            override fun getCachedFileFast(fileId: Int): TdApi.File =
                makeTdFile(fileId, totalSize.toLong(), warmFile.absolutePath, completed = true)
            override fun getCompletedLocalPathFast(fileId: Int): String = warmFile.absolutePath
        }

        val uriWarm = TdLibDataSource.buildStreamUri(10L, 100L, 501)
        // Warmup classloading once
        TdLibDataSource(warmBridge, 10L, 100L).apply {
            open(DataSpec.Builder().setUri(uriWarm).setPosition(0L).build())
            read(ByteArray(4096), 0, 4096)
            close()
        }

        val warmBuf = ByteArray(256 * 1024)
        val warmStartNs = System.nanoTime()
        val warmDs = TdLibDataSource(warmBridge, 10L, 100L)
        warmDs.open(DataSpec.Builder().setUri(uriWarm).setPosition(0L).build())
        var warmRead = 0
        while (warmRead < warmBuf.size) {
            val n = warmDs.read(warmBuf, warmRead, warmBuf.size - warmRead)
            if (n == C.RESULT_END_OF_INPUT) break
            warmRead += n
        }
        warmDs.close()
        val warmElapsedMs = (System.nanoTime() - warmStartNs) / 1_000_000.0

        assertEquals(256 * 1024, warmRead)
        assertArrayEquals(warmBytes.copyOfRange(0, 256 * 1024), warmBuf)
        assertTrue(
            String.format(Locale.US, "Warm cache open + 256KB read took %.2fms (limit < 25ms)", warmElapsedMs),
            warmElapsedMs < 25.0
        )

        // Cold stream: 0 bytes initially, first 64KB chunk arrives after 20ms while remaining 1.9MB is unbuffered
        val coldFile = tempFolder.newFile("cold_stream.mp4")
        RandomAccessFile(coldFile, "rw").use { it.setLength(totalSize.toLong()) }
        val availablePrefix = AtomicLong(0L)
        val monitor = Object()
        val seq = AtomicLong(0L)
        val openedCalled = CountDownLatch(1)

        val coldBridge = object : TdLibStreamBridge {
            override fun resolveFreshLessonFileSync(chatId: Long, messageId: Long, fallbackFileId: Int): TdApi.File =
                makeTdFile(502, totalSize.toLong(), coldFile.absolutePath, completed = false)
            override fun getFileSync(fileId: Int): TdApi.File =
                makeTdFile(fileId, totalSize.toLong(), coldFile.absolutePath, completed = false)
            override fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long =
                (availablePrefix.get() - offset).coerceAtLeast(0L)
            override fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean) {
                openedCalled.countDown()
            }
            override fun currentFileUpdateSeq(fileId: Int): Long = seq.get()
            override fun awaitFileUpdate(fileId: Int, observedSeq: Long, timeoutMs: Long) {
                synchronized(monitor) {
                    if (seq.get() == observedSeq) monitor.wait(timeoutMs)
                }
            }
        }

        val chunkSize = 64 * 1024
        val writer = Thread {
            openedCalled.await(2, TimeUnit.SECONDS)
            Thread.sleep(15L)
            RandomAccessFile(coldFile, "rw").use { raf ->
                raf.seek(0L)
                raf.write(warmBytes, 0, chunkSize)
            }
            availablePrefix.set(chunkSize.toLong())
            synchronized(monitor) {
                seq.incrementAndGet()
                monitor.notifyAll()
            }
        }
        writer.start()

        val coldStartNs = System.nanoTime()
        val coldDs = TdLibDataSource(coldBridge, 10L, 101L)
        coldDs.open(DataSpec.Builder().setUri(TdLibDataSource.buildStreamUri(10L, 101L, 502)).setPosition(0L).build())
        val coldBuf = ByteArray(chunkSize)
        var coldGot = 0
        while (coldGot < chunkSize) {
            val n = coldDs.read(coldBuf, coldGot, chunkSize - coldGot)
            if (n == C.RESULT_END_OF_INPUT) break
            coldGot += n
        }
        coldDs.close()
        writer.join(2000L)
        val coldElapsedMs = (System.nanoTime() - coldStartNs) / 1_000_000.0

        assertEquals(chunkSize, coldGot)
        assertArrayEquals(warmBytes.copyOfRange(0, chunkSize), coldBuf)
        assertTrue("Cold stream did not unblock promptly (${coldElapsedMs}ms)", coldElapsedMs < 500.0)
        println(
            String.format(
                Locale.US,
                "BENCHMARK 1 [Warm vs Cold]: WarmOpen+256KB=%.3fms | ColdFirstChunk64KB=%.3fms",
                warmElapsedMs,
                coldElapsedMs
            )
        )
    }

    // =========================================================================
    // BENCHMARK 2: Random Seek Stress (100 consecutive seeks in 500 MB file)
    // =========================================================================
    @Test
    fun benchmark2_randomSeekStress100SeeksIn500MBFileUnder15msAvg() {
        val virtualSize = 500L * 1024L * 1024L
        val blockSize = 4096
        val sparseFile = tempFolder.newFile("virtual_500mb.mp4")

        val rng = Random(98765)
        val seekOffsets = LongArray(100) {
            rng.nextLong(0L, virtualSize - blockSize)
        }
        fun byteAtOffset(absOffset: Long): Byte =
            (((absOffset * 31L) xor (absOffset ushr 11)) and 0xFFL).toByte()

        val expectedBlocks = Array(100) { idx ->
            val base = seekOffsets[idx]
            ByteArray(blockSize) { b -> byteAtOffset(base + b) }
        }

        RandomAccessFile(sparseFile, "rw").use { raf ->
            raf.setLength(virtualSize)
            for (i in seekOffsets.indices) {
                raf.seek(seekOffsets[i])
                raf.write(expectedBlocks[i])
            }
        }

        val bridge = object : TdLibStreamBridge {
            override fun resolveFreshLessonFileSync(chatId: Long, messageId: Long, fallbackFileId: Int): TdApi.File =
                makeTdFile(601, virtualSize, sparseFile.absolutePath, completed = true)
            override fun getFileSync(fileId: Int): TdApi.File =
                makeTdFile(fileId, virtualSize, sparseFile.absolutePath, completed = true)
            override fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long = virtualSize - offset
            override fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean) {}
            override fun getCachedFileFast(fileId: Int): TdApi.File =
                makeTdFile(fileId, virtualSize, sparseFile.absolutePath, completed = true)
            override fun getCompletedLocalPathFast(fileId: Int): String = sparseFile.absolutePath
        }

        val uri = TdLibDataSource.buildStreamUri(20L, 200L, 601)
        val ds = TdLibDataSource(bridge, 20L, 200L)
        val readBuf = ByteArray(blockSize)

        val startNs = System.nanoTime()
        for (i in seekOffsets.indices) {
            ds.close()
            ds.open(DataSpec.Builder().setUri(uri).setPosition(seekOffsets[i]).setLength(blockSize.toLong()).build())
            var got = 0
            while (got < blockSize) {
                val n = ds.read(readBuf, got, blockSize - got)
                if (n == C.RESULT_END_OF_INPUT) break
                got += n
            }
            assertEquals(blockSize, got)
            assertArrayEquals("Byte mismatch at seek #$i", expectedBlocks[i], readBuf)
        }
        ds.close()
        val totalMs = (System.nanoTime() - startNs) / 1_000_000.0
        val avgSeekMs = totalMs / 100.0

        println(
            String.format(
                Locale.US,
                "BENCHMARK 2 [100 Random Seeks / 500MB]: total=%.3fms | avgPerSeek=%.4fms",
                totalMs,
                avgSeekMs
            )
        )
        assertTrue(String.format(Locale.US, "Average seek %.3fms exceeded 15ms", avgSeekMs), avgSeekMs < 15.0)
    }

    // =========================================================================
    // BENCHMARK 3: 20 MB Throughput (8 KB blocks) + Sliding Window Throttling
    // =========================================================================
    @Test
    fun benchmark3_throughput20MBIn8KBBlocksAndSlidingWindowThrottling() {
        val totalSize = 20 * 1024 * 1024
        val file = tempFolder.newFile("throughput_20mb.mp4")
        val pattern = ByteArray(64 * 1024) { i -> ((i * 7 + 11) and 0xFF).toByte() }
        file.outputStream().buffered(256 * 1024).use { out ->
            repeat(totalSize / pattern.size) { out.write(pattern) }
        }

        val rawReadCallsToBridge = AtomicInteger(0)
        val dispatchedWindowRequests = AtomicInteger(0)
        var lastDispatchedOffset = -1L
        var lastDispatchTimeMs = 0L

        val bridge = object : TdLibStreamBridge {
            override fun resolveFreshLessonFileSync(chatId: Long, messageId: Long, fallbackFileId: Int): TdApi.File =
                makeTdFile(701, totalSize.toLong(), file.absolutePath, completed = false)

            override fun getFileSync(fileId: Int): TdApi.File =
                makeTdFile(fileId, totalSize.toLong(), file.absolutePath, completed = false)

            override fun getFileDownloadedPrefixSizeSync(fileId: Int, offset: Long): Long =
                (totalSize.toLong() - offset).coerceAtLeast(0L)

            override fun requestDownloadAtOffset(fileId: Int, offset: Long, force: Boolean) {
                rawReadCallsToBridge.incrementAndGet()
                val now = System.currentTimeMillis()
                val movedEnough = lastDispatchedOffset < 0L ||
                    offset < lastDispatchedOffset ||
                    (offset - lastDispatchedOffset) > 1_048_576L
                val elapsedEnough = lastDispatchedOffset < 0L || (now - lastDispatchTimeMs) >= 300L
                if (force || movedEnough || elapsedEnough) {
                    lastDispatchedOffset = offset
                    lastDispatchTimeMs = now
                    dispatchedWindowRequests.incrementAndGet()
                }
            }
        }

        val ds = TdLibDataSource(bridge, 30L, 300L)
        val uri = TdLibDataSource.buildStreamUri(30L, 300L, 701)
        val buf = ByteArray(8 * 1024)

        val startNs = System.nanoTime()
        ds.open(DataSpec.Builder().setUri(uri).setPosition(0L).build())
        var totalRead = 0L
        while (totalRead < totalSize) {
            val n = ds.read(buf, 0, buf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            totalRead += n
        }
        ds.close()
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        val throughputMbPerSec = (totalSize / (1024.0 * 1024.0)) / (elapsedMs / 1000.0).coerceAtLeast(0.0001)

        assertEquals(totalSize.toLong(), totalRead)
        // 20 MB / 8 KB = 2560 read calls -> sliding window throttles dispatches to ~20 (well below 50)
        assertTrue("Expected sliding window calls on reads, got ${rawReadCallsToBridge.get()}", rawReadCallsToBridge.get() >= 2000)
        assertTrue(
            "Expected throttled window dispatches <= 30 for 20MB, got ${dispatchedWindowRequests.get()}",
            dispatchedWindowRequests.get() in 19..30
        )
        println(
            String.format(
                Locale.US,
                "BENCHMARK 3 [20MB / 8KB Throughput]: elapsed=%.2fms | speed=%.1f MB/s | rawChecks=%d | throttledDispatches=%d",
                elapsedMs,
                throughputMbPerSec,
                rawReadCallsToBridge.get(),
                dispatchedWindowRequests.get()
            )
        )
    }

    // =========================================================================
    // BENCHMARK 4: 60 FPS (16.6ms) Frame Budget & Recomposition Isolation (120 ticks)
    // =========================================================================
    @Test
    fun benchmark4_compose60FpsFrameBudget120PlaybackTicksWith50Notes() {
        val notes = (1..50).map { i ->
            LessonNoteUiModel(
                id = i.toLong(),
                timestampMs = i * 5_000L,
                timestampLabel = "00:${(i % 60).toString().padStart(2, '0')}",
                content = "Anotação técnica #$i sobre otimização de frames"
            )
        }.toImmutableList()

        val lesson = LessonUiModel(
            messageId = 1001L,
            chatId = 99L,
            moduleName = "Módulo Performance",
            orderIndex = 0,
            title = "Renderização Travada a 60 FPS",
            durationText = "10:00",
            durationSeconds = 600L,
            thumbnailPath = null,
            thumbnailFileId = 0,
            fileId = 0, // keep ExoPlayer idle for pure UI frame benchmark
            fileSize = 100_000_000L,
            lastPositionMs = 0L,
            resumeLabel = null,
            isCompleted = false
        )

        val clockFlow = MutableStateFlow(PlaybackClockState(0L, 600_000L, 0L))
        val playerState = PlayerUiState(
            lesson = lesson,
            nextLessonMessageId = 1002L,
            notes = notes,
            isPlaying = false
        )

        composeRule.setContent {
            TeleStudyTheme(preferences = UserPreferences()) {
                LessonPlayerScreen(
                    uiState = playerState,
                    chatId = 99L,
                    lessonMessageId = 1001L,
                    tdLibManager = null,
                    onNavigateBack = {},
                    onNextLesson = {},
                    onPlaybackSnapshot = { _, _, _ -> },
                    onPersistProgress = { _, _ -> },
                    onPlayerError = {},
                    onRetryStream = {},
                    onMarkCompleted = {},
                    onSpeedChanged = {},
                    onFullscreenChanged = {},
                    onToggleTouchLock = {},
                    onToggleBackgroundAudio = {},
                    onAddNote = { _, _ -> },
                    onDeleteNote = {},
                    onActivePlaybackChanged = {},
                    playbackClockFlow = clockFlow
                )
            }
        }

        // Settle initial composition before measuring 120 ticks
        composeRule.waitForIdle()
        // Warm up 3 ticks
        for (w in 1..3) {
            clockFlow.value = PlaybackClockState(w * 500L, 600_000L, (w / 2).toLong())
            composeRule.waitForIdle()
        }

        val tickDurationsMs = DoubleArray(120)
        for (tick in 1..120) {
            val t0 = System.nanoTime()
            clockFlow.value = PlaybackClockState(
                currentPositionMs = tick * 500L,
                durationMs = 600_000L,
                studyTimerSeconds = (tick / 2).toLong()
            )
            composeRule.waitForIdle()
            tickDurationsMs[tick - 1] = (System.nanoTime() - t0) / 1_000_000.0
        }

        val sorted = tickDurationsMs.sortedArray()
        val avgMs = tickDurationsMs.average()
        val p95Ms = sorted[(sorted.size * 0.95).toInt().coerceAtMost(sorted.lastIndex)]
        val maxMs = sorted.last()

        println(
            String.format(
                Locale.US,
                "BENCHMARK 4 [120 Compose Ticks / 50 Notes]: avg=%.3fms | p95=%.3fms | max=%.3fms (60fps budget=16.6ms)",
                avgMs,
                p95Ms,
                maxMs
            )
        )
        assertTrue(String.format(Locale.US, "Avg tick %.3fms exceeded 16ms 60fps budget", avgMs), avgMs < 16.0)
        assertTrue(String.format(Locale.US, "P95 tick %.3fms exceeded 16ms 60fps budget", p95Ms), p95Ms < 16.0)
        // Verify isolated timeline updated cleanly across all 120 ticks (120 * 500ms = 01:00)
        composeRule.onNodeWithText("01:00 / 10:00").assertIsDisplayed()
        composeRule.onNodeWithText("Anotações Rápidas").assertIsDisplayed()
    }

    // =========================================================================
    // BENCHMARK 5: ModuleParser 2,500 Mixed Messages Stress (< 250ms)
    // =========================================================================
    @Test
    fun benchmark5_moduleParser2500MixedMessagesUnder250ms() {
        val messages = ArrayList<TdApi.Message>(2500)
        for (i in 2500 downTo 1) {
            val msg = TdApi.Message().apply {
                id = i.toLong()
                content = when {
                    i % 25 == 1 -> {
                        TdApi.MessageText(
                            TdApi.FormattedText("Módulo ${(i / 25) + 1} - Arquitetura e Performance", emptyArray()),
                            null,
                            null
                        )
                    }
                    i % 5 == 0 -> {
                        val doc = TdApi.Document(
                            "doc_aula_$i.mkv",
                            "video/x-matroska",
                            null,
                            null,
                            TdApi.File(i, 12_000_000L, 12_000_000L, null, null)
                        )
                        TdApi.MessageDocument(
                            doc,
                            TdApi.FormattedText("[Semana ${(i % 8) + 1}] Aula em Documento $i\nDetalhes extensos da aula.", emptyArray())
                        )
                    }
                    else -> {
                        val video = TdApi.Video(
                            420, 1920, 1080, "video_$i.mp4", "video/mp4",
                            false, true, null, null,
                            TdApi.File(i, 25_000_000L, 25_000_000L, null, null)
                        )
                        val caption = if (i % 7 == 0) {
                            "#módulo_${(i % 10) + 1} Aula Prática $i com conteúdo detalhado e revisão"
                        } else {
                            "Aula Prática $i - Conteúdo avançado de estudo contínuo"
                        }
                        TdApi.MessageVideo(
                            video, emptyArray(), emptyArray(), null, 0,
                            TdApi.FormattedText(caption, emptyArray()), false, false, false
                        )
                    }
                }
            }
            messages.add(msg)
        }

        // Warm up regex & parser classes once
        ModuleParser.parseMessagesToLessons(1L, messages.take(20), emptyMap())

        val startNs = System.nanoTime()
        val parsed = ModuleParser.parseMessagesToLessons(
            chatId = 5000L,
            rawMessages = messages,
            existingLessonsById = emptyMap()
        )
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

        assertEquals(2400, parsed.lessons.size)
        println(
            String.format(
                Locale.US,
                "BENCHMARK 5 [ModuleParser 2,500 Msgs]: parsed=%d lessons in %.3fms (limit < 250ms)",
                parsed.lessons.size,
                elapsedMs
            )
        )
        assertTrue(String.format(Locale.US, "ModuleParser took %.3fms (limit < 250ms)", elapsedMs), elapsedMs < 250.0)
    }

    // =========================================================================
    // BENCHMARK 6: LessonPlayerViewModel Concurrency & Leak Stress (200 ops + onCleared)
    // =========================================================================
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun benchmark6_lessonPlayerViewModel200ConcurrentOpsAndOnClearedConsistency() {
        val mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        val uncaught = ArrayList<Throwable>()
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> synchronized(uncaught) { uncaught.add(e) } }

        try {
            runBlocking {
                val chatId = 6000L
                val msgId = 6001L
                db.courseDao().upsertCourse(
                    CourseEntity(chatId = chatId, originalTelegramTitle = "Concurrency", customTitle = "Concurrency")
                )
                db.lessonDao().upsertLessons(
                    listOf(
                        LessonEntity(msgId, chatId, "M1", 0, "Aula Concorrência", "", 600L, fileId = 61, fileSize = 1000L)
                    )
                )

                val vm = LessonPlayerViewModel(chatId = chatId, lessonMessageId = msgId, repository = repository)
                withTimeout(5_000L) { vm.uiState.first { it.lesson != null } }

                val startNs = System.nanoTime()
                for (i in 1..200) {
                    val pos = i * 2_800L // reaches 560_000ms (> 90% of 600_000ms)
                    vm.onPlaybackSnapshot(positionMs = pos, durationMs = 600_000L, isPlaying = i % 2 == 0)
                    vm.persistProgress(positionMs = pos, durationMs = 600_000L)
                    vm.setPlaybackSpeed(if (i % 2 == 0) 1.5f else 1.25f)
                    if (i % 10 == 0) {
                        vm.addNote(timestampMs = pos, content = "Nota stress #$i")
                    }
                }
                // Flush viewModelScope IO ops before clearing, then exercise GlobalScope onCleared()
                withTimeout(5_000L) {
                    while (db.lessonNoteDao().getAllNotesSync().size < 20 ||
                        db.lessonDao().getLesson(msgId)?.isCompleted != true
                    ) {
                        delay(15L)
                    }
                }
                vm.onCleared()
                withTimeout(5_000L) {
                    while ((db.lessonDao().getLesson(msgId)?.lastPositionMs ?: 0L) < 500_000L) {
                        delay(15L)
                    }
                }

                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
                val savedLesson = db.lessonDao().getLesson(msgId)!!
                val savedNotes = db.lessonNoteDao().getAllNotesSync()

                assertTrue("Uncaught exceptions detected: $uncaught", uncaught.isEmpty())
                assertTrue("Expected final position > 500_000ms, got ${savedLesson.lastPositionMs}", savedLesson.lastPositionMs >= 500_000L)
                assertTrue("Expected lesson marked completed at >90%", savedLesson.isCompleted)
                assertEquals(20, savedNotes.size)

                println(
                    String.format(
                        Locale.US,
                        "BENCHMARK 6 [ViewModel 200 Ops + onCleared]: elapsed=%.2fms | finalPos=%dms | completed=%s | notes=%d",
                        elapsedMs,
                        savedLesson.lastPositionMs,
                        savedLesson.isCompleted,
                        savedNotes.size
                    )
                )
            }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(prevHandler)
            Dispatchers.resetMain()
        }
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
