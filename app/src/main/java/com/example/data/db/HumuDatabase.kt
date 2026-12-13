package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ChatMessageEntity::class, CheckInEntity::class, CommandLogEntity::class],
    version = 1,
    exportSchema = false
)
abstract class HumuDatabase : RoomDatabase() {
    abstract fun humuDao(): HumuDao

    companion object {
        @Volatile
        private var INSTANCE: HumuDatabase? = null

        fun getInstance(context: Context): HumuDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HumuDatabase::class.java,
                    "humu_ai_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
