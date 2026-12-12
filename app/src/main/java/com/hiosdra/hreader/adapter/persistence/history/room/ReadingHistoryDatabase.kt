package com.hiosdra.hreader.adapter.persistence.history.room

import androidx.room.Database
import androidx.room.RoomDatabase

const val READING_HISTORY_DATABASE_NAME = "hreader-history"

@Database(
    entities = [
        ReadingSessionEntity::class,
        ListImpressionEntity::class,
        InteractionEventEntity::class
    ],
    version = 1
)
abstract class ReadingHistoryDatabase : RoomDatabase() {
    abstract fun readingHistoryDao(): ReadingHistoryDao
}
