package com.hiosdra.hreader.adapter.persistence.room.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleBody
import com.hiosdra.hreader.core.domain.model.ArticleStatus

@Dao
abstract class FeedBoilerplateDao {
    @Query(
        "SELECT id, content FROM articles WHERE feedId = :feedId AND content IS NOT NULL AND content != '' " +
            "ORDER BY publishedAt DESC, id DESC LIMIT :limit"
    )
    abstract suspend fun getRecentBodies(feedId: Long, limit: Int): List<ArticleBody>

    @Query(
        "SELECT id, content FROM articles WHERE feedId = :feedId AND content IS NOT NULL AND content != '' " +
            "AND (status IS NULL OR status != :readStatus) " +
            "ORDER BY publishedAt DESC, id DESC LIMIT :limit"
    )
    abstract suspend fun getUnreadBodies(
        feedId: Long,
        limit: Int,
        readStatus: ArticleStatus = ArticleStatus.READ
    ): List<ArticleBody>

    @Query("SELECT id, content FROM articles WHERE id IN (:ids) AND content IS NOT NULL AND content != ''")
    abstract suspend fun getBodies(ids: List<String>): List<ArticleBody>

    @Query("UPDATE articles SET preview = :preview WHERE id = :id AND (preview IS NULL OR preview != :preview)")
    abstract suspend fun setPreview(id: String, preview: String)

    @Transaction
    open suspend fun setPreviews(previews: Map<String, String>) {
        previews.forEach { (id, preview) -> setPreview(id, preview) }
    }
}
