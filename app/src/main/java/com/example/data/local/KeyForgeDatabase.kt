package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        GameEntryEntity::class,
        KeymapProfileEntity::class,
        KeyNodeEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class KeyForgeDatabase : RoomDatabase() {
    abstract fun keyForgeDao(): KeyForgeDao

    companion object {
        @Volatile
        private var INSTANCE: KeyForgeDatabase? = null

        fun getInstance(context: Context): KeyForgeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KeyForgeDatabase::class.java,
                    "keyforge_local.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
