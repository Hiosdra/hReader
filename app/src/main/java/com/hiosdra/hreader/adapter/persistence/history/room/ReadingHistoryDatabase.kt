package com.hiosdra.hreader.adapter.persistence.history.room

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

const val READING_HISTORY_DATABASE_NAME = "hreader-history"

@Database(
    entities = [
        ReadingSessionEntity::class,
        ListImpressionEntity::class,
        InteractionEventEntity::class,
        InterestSignalEntity::class
    ],
    version = 2
)
abstract class ReadingHistoryDatabase : RoomDatabase() {
    abstract fun readingHistoryDao(): ReadingHistoryDao
}

val READING_HISTORY_MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `interest_signals` (
                `articleKey` TEXT NOT NULL,
                `articleUrl` TEXT NOT NULL,
                `feedUrl` TEXT,
                `vector` BLOB NOT NULL,
                `modelId` TEXT NOT NULL,
                `readAt` INTEGER NOT NULL,
                PRIMARY KEY(`articleKey`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_interest_signals_modelId` ON `interest_signals` (`modelId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_interest_signals_readAt` ON `interest_signals` (`readAt`)")
    }
}
