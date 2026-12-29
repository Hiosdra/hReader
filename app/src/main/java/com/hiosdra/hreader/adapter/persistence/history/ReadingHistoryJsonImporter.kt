package com.hiosdra.hreader.adapter.persistence.history

import com.hiosdra.hreader.adapter.persistence.history.room.InteractionEventEntity
import com.hiosdra.hreader.adapter.persistence.history.room.ListImpressionEntity
import com.hiosdra.hreader.adapter.persistence.history.room.ReadingSessionEntity
import com.hiosdra.hreader.core.application.history.ArticleInteraction
import com.hiosdra.hreader.core.application.history.ArticleOpenSource
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.time.Instant
import kotlin.math.roundToLong

private const val MILLIS_PER_SECOND = 1000.0

class ReadingHistoryJsonImporter(moshi: Moshi = Moshi.Builder().build()) {
    private val adapter = moshi.adapter(ExportedReadingHistory::class.java)

    internal fun read(json: String): ImportedReadingHistory {
        val exported = checkNotNull(adapter.fromJson(json)) { "The reading history file is empty" }
        check(exported.formatVersion == READING_HISTORY_FORMAT_VERSION) {
            "Unsupported reading history format ${exported.formatVersion}"
        }
        return ImportedReadingHistory(
            sessions = exported.readingSessions
                .filter { session -> ArticleOpenSource.entries.any { it.name == session.source } }
                .map { it.toEntity() },
            impressions = exported.listImpressions.map { it.toEntity() },
            interactions = exported.interactions
                .filter { event -> ArticleInteraction.entries.any { it.name == event.type } }
                .map { it.toEntity() }
        )
    }
}

internal data class ImportedReadingHistory(
    val sessions: List<ReadingSessionEntity>,
    val impressions: List<ListImpressionEntity>,
    val interactions: List<InteractionEventEntity>
)

@JsonClass(generateAdapter = true)
internal data class ExportedReadingHistory(
    val formatVersion: Int,
    val readingSessions: List<ExportedSession>,
    val listImpressions: List<ExportedImpression>,
    val interactions: List<ExportedInteraction>
)

@JsonClass(generateAdapter = true)
internal data class ExportedSession(
    val articleKey: String,
    val entryId: Long,
    val url: String?,
    val title: String?,
    val feedUrl: String?,
    val feedTitle: String?,
    val publishedAt: String?,
    val wordCount: Int?,
    val source: String,
    val startedAt: String,
    val endedAt: String,
    val activeSeconds: Double,
    val startProgress: Float,
    val maxProgress: Float,
    val endProgress: Float
) {
    fun toEntity() = ReadingSessionEntity(
        articleKey = articleKey,
        entryId = entryId,
        articleUrl = url,
        title = title,
        feedUrl = feedUrl,
        feedTitle = feedTitle,
        publishedAt = publishedAt?.toMillis(),
        wordCount = wordCount,
        source = source,
        startedAt = startedAt.toMillis(),
        endedAt = endedAt.toMillis(),
        activeMillis = (activeSeconds * MILLIS_PER_SECOND).roundToLong().coerceAtLeast(0L),
        startProgress = startProgress.coerceIn(0f, 1f),
        maxProgress = maxProgress.coerceIn(0f, 1f),
        endProgress = endProgress.coerceIn(0f, 1f)
    )
}

@JsonClass(generateAdapter = true)
internal data class ExportedImpression(
    val articleKey: String,
    val entryId: Long,
    val url: String?,
    val title: String?,
    val feedUrl: String?,
    val feedTitle: String?,
    val publishedAt: String?,
    val firstSeenAt: String,
    val lastSeenAt: String,
    val seenCount: Int
) {
    fun toEntity() = ListImpressionEntity(
        articleKey = articleKey,
        entryId = entryId,
        articleUrl = url,
        title = title,
        feedUrl = feedUrl,
        feedTitle = feedTitle,
        publishedAt = publishedAt?.toMillis(),
        firstSeenAt = firstSeenAt.toMillis(),
        lastSeenAt = lastSeenAt.toMillis(),
        seenCount = seenCount.coerceAtLeast(1)
    )
}

@JsonClass(generateAdapter = true)
internal data class ExportedInteraction(
    val articleKey: String,
    val entryId: Long,
    val url: String?,
    val title: String?,
    val feedUrl: String?,
    val feedTitle: String?,
    val type: String,
    val occurredAt: String
) {
    fun toEntity() = InteractionEventEntity(
        articleKey = articleKey,
        entryId = entryId,
        articleUrl = url,
        title = title,
        feedUrl = feedUrl,
        feedTitle = feedTitle,
        type = type,
        occurredAt = occurredAt.toMillis()
    )
}

private fun String.toMillis(): Long = Instant.parse(this).toEpochMilli()
