package com.repostzap.core.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [
        ScannedRepostEntity::class,
        CleanupRunEntity::class,
        CleanupLogEntryEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class RepostZapDatabase : RoomDatabase() {
    abstract fun scannedRepostDao(): ScannedRepostDao
    abstract fun cleanupHistoryDao(): CleanupHistoryDao

    companion object {
        const val DATABASE_NAME = "repostzap.db"
        val ALL_MIGRATIONS: Array<Migration> = emptyArray()
    }
}
