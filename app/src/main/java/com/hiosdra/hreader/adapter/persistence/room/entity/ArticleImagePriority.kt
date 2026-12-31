package com.hiosdra.hreader.adapter.persistence.room.entity

data class ArticleImagePriority(
    val readingRank: Int,
    val publishedAt: Long,
    val entryId: Long
) : Comparable<ArticleImagePriority> {
    override fun compareTo(other: ArticleImagePriority): Int =
        compareValuesBy(this, other, { it.readingRank }, { it.publishedAt }, { it.entryId })
}

data class PendingArticleImage(
    val entryId: Long,
    val originalUrl: String,
    val readingRank: Int,
    val publishedAt: Long
) {
    val priority: ArticleImagePriority
        get() = ArticleImagePriority(readingRank, publishedAt, entryId)
}

data class StoredArticleImage(
    val id: String,
    val entryId: Long,
    val localFilePath: String,
    val fileSize: Long?,
    val readingRank: Int,
    val publishedAt: Long
) {
    val priority: ArticleImagePriority
        get() = ArticleImagePriority(readingRank, publishedAt, entryId)
}
