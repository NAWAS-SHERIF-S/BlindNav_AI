package com.blindnavai.app.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ReadingHistoryEntity::class,
        SavedWaypointEntity::class,
        ObstacleLogEntity::class,
        EmergencyContactEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class BlindNavDatabase : RoomDatabase() {
    abstract fun readingHistoryDao(): ReadingHistoryDao
    abstract fun savedWaypointDao(): SavedWaypointDao
    abstract fun obstacleLogDao(): ObstacleLogDao
    abstract fun emergencyContactDao(): EmergencyContactDao

    fun savedDestinationDao(): SavedDestinationDao = savedWaypointDao()

    companion object {
        @Volatile
        private var INSTANCE: BlindNavDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE saved_waypoints ADD COLUMN addressQuery TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE saved_waypoints ADD COLUMN hasCoordinates INTEGER NOT NULL DEFAULT 1"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS emergency_contacts (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        phoneNumber TEXT NOT NULL,
                        relationship TEXT NOT NULL DEFAULT '',
                        isPrimary INTEGER NOT NULL DEFAULT 0,
                        createdAtEpochMs INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): BlindNavDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    BlindNavDatabase::class.java,
                    "blindnav_ai.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
