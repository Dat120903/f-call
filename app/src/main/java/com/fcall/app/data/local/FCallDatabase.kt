package com.fcall.app.data.local

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import android.content.Context
import com.fcall.app.data.model.*

@Database(
    entities = [
        Customer::class,
        CallLog::class,
        SmsMessage::class,
        Recording::class
    ],
    version = 3,
    exportSchema = false
)
abstract class FCallDatabase : RoomDatabase() {
    
    abstract fun customerDao(): CustomerDao
    abstract fun callLogDao(): CallLogDao
    abstract fun smsMessageDao(): SmsMessageDao
    abstract fun recordingDao(): RecordingDao
    
    companion object {
        private const val DATABASE_NAME = "fcall_database"
        
        @Volatile
        private var INSTANCE: FCallDatabase? = null
        
        fun getInstance(context: Context): FCallDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    FCallDatabase::class.java,
                    DATABASE_NAME
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
        
        /**
         * Clear all data - used by Kill Switch
         */
        suspend fun clearAllData() {
            INSTANCE?.let { db ->
                db.customerDao().deleteAll()
                db.callLogDao().deleteAll()
                db.smsMessageDao().deleteAll()
                db.recordingDao().deleteAll()
            }
        }
    }
}
