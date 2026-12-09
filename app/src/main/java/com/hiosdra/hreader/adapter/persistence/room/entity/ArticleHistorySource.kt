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
