package com.hiosdra.hreader.adapter.persistence

import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleStoryDao
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEmbedding
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleStoryLink
import com.hiosdra.hreader.core.application.port.out.StoryStore
import com.hiosdra.hreader.core.application.story.StoryArticle
import com.hiosdra.hreader.core.application.story.StoryCandidate
import com.hiosdra.hreader.core.application.story.StoryEmbedding
import com.hiosdra.hreader.core.application.story.StoryLink
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant

internal class StoryRepository(
    private val dao: ArticleStoryDao
) : StoryStore {
    override suspend fun articlesMissingEmbedding(since: Instant, modelId: String, limit: Int): List<StoryCandidate> =
        dao.getArticlesMissingEmbedding(since, modelId, limit).mapNotNull { row ->
            val entryId = row.articleId.toLongOrNull() ?: return@mapNotNull null
            StoryCandidate(entryId, row.feedUrl, row.title, row.preview, row.publishedAt)
        }

    override suspend fun saveEmbeddings(embeddings: Map<Long, FloatArray>, modelId: String, embeddedAt: Instant) {
        dao.upsertEmbeddings(
            embeddings.map { (entryId, vector) -> ArticleEmbedding(entryId, vector.toBytes(), modelId, embeddedAt) }
        )
    }

    override suspend fun embeddingsSince(since: Instant, modelId: String): List<StoryEmbedding> =
        dao.getEmbeddingsSince(since, modelId).map { row ->
            StoryEmbedding(row.entryId, row.feedUrl, row.publishedAt, row.vector.toFloats())
        }

    override suspend fun replaceLinks(windowEntryIds: List<Long>, links: List<StoryLink>) {
        dao.replaceLinks(windowEntryIds, links.map { ArticleStoryLink(it.entryId, it.storyId, it.similarity) })
    }

    override fun observeStoryArticles(entryId: Long): Flow<List<StoryArticle>> =
        dao.observeStoryArticles(entryId).map { rows ->
            rows.mapNotNull { row ->
                val id = row.articleId.toLongOrNull() ?: return@mapNotNull null
                StoryArticle(
                    id = id,
                    title = row.title,
                    feedId = row.feedId,
                    feedTitle = row.feedTitle.orEmpty(),
                    publishedAt = row.publishedAt,
                    isRead = row.status == ArticleStatus.READ
                )
            }
        }.distinctUntilChanged()

    override suspend fun deleteOrphans() {
        dao.deleteOrphanEmbeddings()
        dao.deleteOrphanLinks()
    }

    override suspend fun clear() {
        dao.clearLinks()
        dao.clearEmbeddings()
    }
}

internal fun FloatArray.toBytes(): ByteArray {
    val buffer = ByteBuffer.allocate(size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    forEach(buffer::putFloat)
    return buffer.array()
}

internal fun ByteArray.toFloats(): FloatArray {
    val buffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
    return FloatArray(size / Float.SIZE_BYTES) { buffer.getFloat() }
}
