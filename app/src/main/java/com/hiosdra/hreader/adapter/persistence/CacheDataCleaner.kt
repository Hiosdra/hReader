package com.hiosdra.hreader.adapter.persistence

import androidx.room.withTransaction
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.core.application.port.out.CacheMaintenanceStore
import com.hiosdra.hreader.core.application.port.out.FeedIconStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class CacheDataCleaner(
    private val db: AppDatabase,
    private val imagesDir: File,
    private val pagesDir: File,
    private val maintenance: CacheMaintenanceStore? = null,
    private val feedIcons: FeedIconStore? = null,
    private val clearFeedCaches: suspend () -> Unit = {}
) {
    suspend fun clearAll() {
        feedIcons?.clear()
        withContext(Dispatchers.IO) {
            imagesDir.listFiles()?.forEach { it.deleteRecursively() }
            pagesDir.listFiles()?.forEach { it.deleteRecursively() }
        }
        db.withTransaction {
            val articleImageDao = db.articleImageDao()
            val articleRecordDao = db.articleRecordDao()
            db.articleCredibilityDao().clearAll()
            db.articleAiOverviewDao().clearAll()
            db.articleAiSummaryDao().clearAll()
            db.articleContentDao().clearAll()
            articleImageDao.clearAll()
            articleImageDao.clearExpectedImages()
            db.articlePageSnapshotDao().clearAll()
            db.articleReadingPositionDao().clearAll()
            articleRecordDao.clearAll()
            articleRecordDao.clearSearchIndex()
            db.feedDao().clearAll()
            db.stagingDao().deleteAll()
            db.articleStoryDao().clearEmbeddings()
            db.articleStoryDao().clearTriage()
            db.articleStoryDao().clearLinks()
        }
        clearFeedCaches()
    }

    suspend fun repair() {
        maintenance?.maintain()
    }
}
