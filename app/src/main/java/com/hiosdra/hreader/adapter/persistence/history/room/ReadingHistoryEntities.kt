package com.hiosdra.hreader.adapter.persistence.history.room

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "reading_sessions",
    indices = [Index("articleKey"), Index("feedUrl"), Index("startedAt")]
)
data class ReadingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val articleKey: String,
    val entryId: Long,
    val articleUrl: String?,
    val title: String?,
    val feedUrl: String?,
    val feedTitle: String?,
    val publishedAt: Long?,
    val wordCount: Int?,
    val source: String,
    val startedAt: Long,
    val endedAt: Long,
    val activeMillis: Long,
    val startProgress: Float,
    val maxProgress: Float,
    val endProgress: Float
)

@Entity(
    tableName = "list_impressions",
    indices = [Index("feedUrl"), Index("lastSeenAt")]
)
data class ListImpressionEntity(
    @PrimaryKey val articleKey: String,
    val entryId: Long,
    val articleUrl: String?,
    val title: String?,
    val feedUrl: String?,
    val feedTitle: String?,
    val publishedAt: Long?,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
    val seenCount: Int
)

@Entity(
    tableName = "interaction_events",
    indices = [Index("articleKey"), Index("feedUrl"), Index(value = ["type", "occurredAt"])]
)
data class InteractionEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val articleKey: String,
    val entryId: Long,
    val articleUrl: String?,
    val title: String?,
    val feedUrl: String?,
    val feedTitle: String?,
    val type: String,
    val occurredAt: Long
)

data class ReadingHistorySummaryRow(
    val sessionCount: Int,
    val impressionCount: Int,
    val interactionCount: Int,
    val interestSignalCount: Int,
    val since: Long?
)

@Entity(tableName = "interest_signals", indices = [Index("modelId"), Index("readAt")])
class InterestSignalEntity(
    @PrimaryKey val articleKey: String,
    val articleUrl: String,
    val feedUrl: String?,
    val vector: ByteArray,
    val modelId: String,
    val readAt: Long
)

data class DeepReadRow(
    val articleKey: String,
    val articleUrl: String,
    val feedUrl: String?,
    val readAt: Long
)

data class InteractionCountRow(val type: String, val count: Int)
