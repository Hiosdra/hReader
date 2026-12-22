package com.hiosdra.hreader.adapter.persistence.room.entity

import java.time.Instant

data class ArticleHistorySource(
    val articleId: String,
    val url: String,
    val title: String,
    val publishedAt: Instant,
    val feedUrl: String?,
    val feedTitle: String?
)

data class ArticleTitleRow(
    val id: String,
    val title: String
)

data class BriefRow(
    val id: String,
    val url: String,
    val feedUrl: String,
    val feedTitle: String,
    val title: String,
    val preview: String?,
    val publishedAt: Instant,
    val readingTime: Int?,
    val storyId: Long?,
    val vector: ByteArray?,
    val leadImageUrl: String? = null
)
