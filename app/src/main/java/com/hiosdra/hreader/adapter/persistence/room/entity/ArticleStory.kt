package com.hiosdra.hreader.adapter.persistence.room.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "article_embeddings")
class ArticleEmbedding(
    @PrimaryKey val entryId: Long,
    val vector: ByteArray,
    val modelId: String,
    val embeddedAt: Instant
)

@Entity(tableName = "article_story_links", indices = [Index("storyId")])
data class ArticleStoryLink(
    @PrimaryKey val entryId: Long,
    val storyId: Long,
    val similarity: Float
)

data class StoryCandidateRow(
    val articleId: String,
    val title: String,
    val preview: String?,
    val publishedAt: Instant,
    val feedUrl: String
)

class StoredEmbeddingRow(
    val entryId: Long,
    val vector: ByteArray,
    val publishedAt: Instant,
    val feedUrl: String
)

class UrlEmbeddingRow(
    val url: String,
    val feedUrl: String,
    val vector: ByteArray
)

class UrlStoryCandidateRow(
    val articleId: String,
    val url: String,
    val feedUrl: String,
    val title: String,
    val preview: String?,
    val publishedAt: Instant
)
