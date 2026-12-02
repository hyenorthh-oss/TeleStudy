package com.telestudy.app

import android.app.Application
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import com.telestudy.app.data.backup.BackupManager
import com.telestudy.app.data.local.TeleStudyDatabase
import com.telestudy.app.data.preferences.UserPreferencesRepository
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.data.telegram.OfflineDownloadManager
import com.telestudy.app.data.telegram.TdLibManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi

class TeleStudyApplication : Application(), ImageLoaderFactory {

    lateinit var database: TeleStudyDatabase
        private set

    lateinit var preferencesRepository: UserPreferencesRepository
        private set

    lateinit var studyRepository: StudyRepository
        private set

    lateinit var tdLibManager: TdLibManager
        private set

    lateinit var offlineDownloadManager: OfflineDownloadManager
        private set

    lateinit var backupManager: BackupManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = TeleStudyDatabase.getInstance(this)
        preferencesRepository = UserPreferencesRepository(this)
        studyRepository = StudyRepository(
            context = this,
            courseDao = database.courseDao(),
            lessonDao = database.lessonDao(),
            scheduleDao = database.scheduleDao(),
            studyLogDao = database.studyLogDao(),
            lessonNoteDao = database.lessonNoteDao(),
            database = database
        )
        tdLibManager = TdLibManager(
            context = this,
            preferencesRepository = preferencesRepository,
            courseDao = database.courseDao(),
            lessonDao = database.lessonDao()
        )
        offlineDownloadManager = OfflineDownloadManager(tdLibManager)
        backupManager = BackupManager(this, database)
        tdLibManager.startIfNeeded()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun newImageLoader(): ImageLoader {
        // Bound image decoding parallelism so scrolling thumbnails never starves video streaming or DB I/O.
        val imageDispatcher = Dispatchers.IO.limitedParallelism(4)
        return ImageLoader.Builder(this)
            .dispatcher(imageDispatcher)
            .fetcherDispatcher(imageDispatcher)
            .decoderDispatcher(imageDispatcher)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(250L * 1024L * 1024L)
                    .build()
            }
            .crossfade(false)
            .allowHardware(true)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .respectCacheHeaders(false)
            .build()
    }
}
