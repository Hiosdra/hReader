package com.hiosdra.hreader.adapter.persistence

import android.util.Log
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleMaintenanceDao
import com.hiosdra.hreader.core.application.content.extractArticlePreview
import com.hiosdra.hreader.core.application.port.out.ArticleMaintenanceStore
import com.hiosdra.hreader.core.application.sync.PrefetchTarget

private const val PREVIEW_BATCH_SIZE = 16
private const val TAG = "ArticleMaintenanceRepository"

internal class ArticleMaintenanceRepository(
    private val articleMaintenanceDao: ArticleMaintenanceDao
) : ArticleMaintenanceStore {
    override suspend fun backfillMissingPreviews(limit: Int): Int {
        var processed = 0
        while (processed < limit) {
            val size = minOf(PREVIEW_BATCH_SIZE, limit - processed)
            val stale = articleMaintenanceDao.getArticlesMissingPreview(size)
            if (stale.isEmpty()) break
            articleMaintenanceDao.setMissingPreviews(
                stale.associate { it.id to extractArticlePreview(it.content).orEmpty() }
            )
            processed += stale.size
            if (stale.size < size) break
        }
        if (processed > 0) Log.d(TAG, "Backfilled $processed article previews")
        return processed
    }

    override suspend fun getPrefetchTargets(): List<PrefetchTarget> = articleMaintenanceDao
        .getPrefetchTargets()
        .mapNotNull { target ->
            target.id.toLongOrNull()?.let { id ->
                PrefetchTarget(id = id, url = target.url, enclosures = target.enclosures)
            }
        }

    override suspend fun getPrefetchTargets(
        limit: Int,
        downloadAllImages: Boolean
    ): List<PrefetchTarget> = articleMaintenanceDao
        .getPrefetchTargetsMissingContent(limit, downloadAllImages)
        .mapNotNull { target ->
            target.id.toLongOrNull()?.let { id ->
                PrefetchTarget(id = id, url = target.url, enclosures = target.enclosures)
            }
        }

    override suspend fun getPrefetchTargetsWithEnclosures(limit: Int): List<PrefetchTarget> = articleMaintenanceDao
        .getPrefetchTargetsWithEnclosures(limit)
        .mapNotNull { target ->
            target.id.toLongOrNull()?.let { id ->
                PrefetchTarget(id = id, url = target.url, enclosures = target.enclosures)
            }
        }
}
