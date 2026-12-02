package com.telestudy.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.telestudy.app.data.local.dao.CourseDao
import com.telestudy.app.data.local.dao.LessonDao
import com.telestudy.app.data.local.dao.LessonNoteDao
import com.telestudy.app.data.local.dao.ScheduleDao
import com.telestudy.app.data.local.dao.StudyLogDao
import com.telestudy.app.data.local.entity.CourseEntity
import com.telestudy.app.data.local.entity.LessonEntity
import com.telestudy.app.data.local.entity.LessonNoteEntity
import com.telestudy.app.data.local.entity.ScheduleSlotEntity
import com.telestudy.app.data.local.entity.StudyLogEntity
import com.telestudy.app.data.local.entity.StudySubjectEntity

@Database(
    entities = [
        CourseEntity::class,
        LessonEntity::class,
        StudySubjectEntity::class,
        ScheduleSlotEntity::class,
        StudyLogEntity::class,
        LessonNoteEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class TeleStudyDatabase : RoomDatabase() {
    abstract fun courseDao(): CourseDao
    abstract fun lessonDao(): LessonDao
    abstract fun scheduleDao(): ScheduleDao
    abstract fun studyLogDao(): StudyLogDao
    abstract fun lessonNoteDao(): LessonNoteDao

    companion object {
        @Volatile
        private var INSTANCE: TeleStudyDatabase? = null

        fun getInstance(context: Context): TeleStudyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TeleStudyDatabase::class.java,
                    "telestudy.db"
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
