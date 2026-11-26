package com.telestudy.app

import android.app.Application
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.telestudy.app.data.backup.BackupManager
import com.telestudy.app.data.local.TeleStudyDatabase
import com.telestudy.app.data.preferences.UserPreferencesRepository
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.data.telegram.OfflineDownloadManager
import com.telestudy.app.data.telegram.TdLibManager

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
            lessonNoteDao = database.lessonNoteDao()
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

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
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
            .crossfade(120)
            .allowHardware(true)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .respectCacheHeaders(false)
            .build()
    }
}
