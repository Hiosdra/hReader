package com.hiosdra.hreader.adapter.persistence.history

import com.hiosdra.hreader.adapter.persistence.history.room.InteractionEventEntity
import com.hiosdra.hreader.adapter.persistence.history.room.ListImpressionEntity
import com.hiosdra.hreader.adapter.persistence.history.room.ReadingSessionEntity
import com.squareup.moshi.Moshi
import java.time.Instant

internal const val READING_HISTORY_FORMAT_VERSION = 1

class ReadingHistoryJsonExporter(moshi: Moshi = Moshi.Builder().build()) {
    private val adapter = moshi.adapter(Any::class.java).serializeNulls().indent("  ")

    fun export(
        exportedAt: Instant,
        sessions: List<ReadingSessionEntity>,
        impressions: List<ListImpressionEntity>,
        interactions: List<InteractionEventEntity>
    ): String = adapter.toJson(
        linkedMapOf(
            "formatVersion" to READING_HISTORY_FORMAT_VERSION,
            "exportedAt" to exportedAt.toString(),
            "readingSessions" to sessions.map { it.toJsonMap() },
            "listImpressions" to impressions.map { it.toJsonMap() },
            "interactions" to interactions.map { it.toJsonMap() }
        )
    )

    private fun ReadingSessionEntity.toJsonMap(): Map<String, Any?> = linkedMapOf(
        "articleKey" to articleKey,
        "entryId" to entryId,
        "url" to articleUrl,
        "title" to title,
        "feedUrl" to feedUrl,
        "feedTitle" to feedTitle,
        "publishedAt" to publishedAt.toIsoString(),
        "wordCount" to wordCount,
        "source" to source,
        "startedAt" to startedAt.toIsoString(),
        "endedAt" to endedAt.toIsoString(),
        "activeSeconds" to activeMillis / MILLIS_PER_SECOND,
        "startProgress" to startProgress.toDouble(),
        "maxProgress" to maxProgress.toDouble(),
        "endProgress" to endProgress.toDouble()
    )

    private fun ListImpressionEntity.toJsonMap(): Map<String, Any?> = linkedMapOf(
        "articleKey" to articleKey,
        "entryId" to entryId,
        "url" to articleUrl,
        "title" to title,
        "feedUrl" to feedUrl,
        "feedTitle" to feedTitle,
        "publishedAt" to publishedAt.toIsoString(),
        "firstSeenAt" to firstSeenAt.toIsoString(),
        "lastSeenAt" to lastSeenAt.toIsoString(),
        "seenCount" to seenCount
    )

    private fun InteractionEventEntity.toJsonMap(): Map<String, Any?> = linkedMapOf(
        "articleKey" to articleKey,
        "entryId" to entryId,
        "url" to articleUrl,
        "title" to title,
        "feedUrl" to feedUrl,
        "feedTitle" to feedTitle,
        "type" to type,
        "occurredAt" to occurredAt.toIsoString()
    )

    private fun Long?.toIsoString(): String? = this?.let { Instant.ofEpochMilli(it).toString() }

    private companion object {
        const val MILLIS_PER_SECOND = 1000.0
    }
}
