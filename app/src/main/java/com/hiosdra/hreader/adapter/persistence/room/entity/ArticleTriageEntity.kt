package com.hiosdra.hreader.adapter.persistence.room.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "article_triage")
data class ArticleTriageEntity(
    @PrimaryKey val entryId: Long,
    val label: String,
    val noiseReason: String?,
    val interestScore: Float?,
    val classifiedAt: Instant
)

class TriageCandidateRow(
    val articleId: String,
    val feedUrl: String,
    val feedTitle: String?,
    val url: String,
    val title: String,
    val preview: String?,
    val storyAlreadyRead: Boolean,
    val vector: ByteArray?,
    val currentLabel: String?
)

data class TriageItemRow(
    val articleId: String,
    val title: String,
    val publishedAt: Instant,
    val label: String?,
    val noiseReason: String?,
    val interestScore: Float?
)

data class TriageFeedRow(
    val id: Long,
    val feedUrl: String,
    val title: String
)

class FeedNoiseRow(val feedId: Long, val title: String?, val count: Int)
