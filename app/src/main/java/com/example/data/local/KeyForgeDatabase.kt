package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        GameEntryEntity::class,
        KeymapProfileEntity::class,
        KeyNodeEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class KeyForgeDatabase : RoomDatabase() {
    abstract fun keyForgeDao(): KeyForgeDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE key_nodes ADD COLUMN loopIntervalMs INTEGER NOT NULL DEFAULT 80")
                db.execSQL("ALTER TABLE key_nodes ADD COLUMN loopTapDurationMs INTEGER NOT NULL DEFAULT 35")
                db.execSQL("ALTER TABLE key_nodes ADD COLUMN loopMaxDurationMs INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE key_nodes ADD COLUMN enabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE key_nodes ADD COLUMN nodeOpacity REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE key_nodes ADD COLUMN mouseAcceleration REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE key_nodes ADD COLUMN viewFrameLeft REAL NOT NULL DEFAULT 0.53")
                db.execSQL("ALTER TABLE key_nodes ADD COLUMN viewFrameTop REAL NOT NULL DEFAULT 0.14")
                db.execSQL("ALTER TABLE key_nodes ADD COLUMN viewFrameRight REAL NOT NULL DEFAULT 0.95")
                db.execSQL("ALTER TABLE key_nodes ADD COLUMN viewFrameBottom REAL NOT NULL DEFAULT 0.86")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE key_nodes ADD COLUMN configJson TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile
        private var INSTANCE: KeyForgeDatabase? = null

        fun getInstance(context: Context): KeyForgeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KeyForgeDatabase::class.java,
                    "keyforge_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
