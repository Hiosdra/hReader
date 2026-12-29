package com.hiosdra.hreader.adapter.persistence.room

import android.app.Application
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = ScopedFtsTriggersTestApplication::class, sdk = [35])
class ScopedFtsTriggersAndIndicesTest {
    private val database = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        AppDatabase::class.java
    )
        .addCallback(AppDatabase.ftsTriggerCallback)
        .allowMainThreadQueries()
        .build()

    @After
    fun tearDown() = database.close()

    @Test
    fun `scoped fts update triggers reindex text changes and keep search intact on status updates`() = runBlocking {
        database.feedDao().insertFeeds(listOf(FeedEntity(1L, "Feed", null, "https://example.com/feed")))
        database.articleRecordDao().insertArticles(
            listOf(
                ArticleEntity(
                    id = "1",
                    title = "Initial Rocket Story",
                    author = "Ada",
                    url = "https://example.com/1",
                    publishedAt = Instant.ofEpochSecond(100),
                    content = "<p>Orbital telemetry</p>",
                    feedId = 1L,
                    readingTime = 2,
                    enclosures = emptyList(),
                    status = ArticleStatus.UNREAD
                )
            )
        )

        val db = database.openHelper.writableDatabase
        val triggerSql = queryString(
            db,
            "SELECT sql FROM sqlite_master WHERE type = 'trigger' AND name = 'room_fts_content_sync_articles_fts_BEFORE_UPDATE'"
        )
        assertTrue(triggerSql.contains("UPDATE OF title, author, content, fullContent"))

        assertEquals(1, queryInt(db, "SELECT COUNT(*) FROM articles_fts WHERE articles_fts MATCH 'Rocket'"))

        database.articleMutationDao().updateStatusForIds(listOf("1"), ArticleStatus.READ, Instant.ofEpochSecond(200))
        database.feedBoilerplateDao().setPreview("1", "Updated preview")
        assertEquals(1, queryInt(db, "SELECT COUNT(*) FROM articles_fts WHERE articles_fts MATCH 'Rocket'"))

        database.articleRecordDao().setFullContent("1", "<p>Supernova spectroscopy</p>")
        assertEquals(1, queryInt(db, "SELECT COUNT(*) FROM articles_fts WHERE articles_fts MATCH 'Supernova'"))
        assertEquals(1, queryInt(db, "SELECT COUNT(*) FROM articles_fts WHERE articles_fts MATCH 'Rocket'"))

        database.articleRecordDao().insertArticles(
            listOf(
                ArticleEntity(
                    id = "1",
                    title = "Renamed Telescope Story",
                    author = "Ada",
                    url = "https://example.com/1",
                    publishedAt = Instant.ofEpochSecond(100),
                    content = "<p>Orbital telemetry</p>",
                    feedId = 1L,
                    readingTime = 2,
                    enclosures = emptyList(),
                    status = ArticleStatus.READ
                )
            )
        )
        assertEquals(0, queryInt(db, "SELECT COUNT(*) FROM articles_fts WHERE articles_fts MATCH 'Rocket'"))
        assertEquals(1, queryInt(db, "SELECT COUNT(*) FROM articles_fts WHERE articles_fts MATCH 'Telescope'"))
    }

    @Test
    fun `main list and counts queries use covering indices without temp sort`() {
        val db = database.openHelper.readableDatabase

        val pageAllPlan = explainPlan(
            db,
            "SELECT a.id FROM articles a WHERE (0 = 1 OR (a.status IS NULL OR a.status != 'READ') " +
                "OR (a.readAt IS NOT NULL AND a.readAt >= 100)) ORDER BY a.publishedAt ASC, a.id ASC LIMIT 40"
        )
        assertTrue(pageAllPlan.any { it.contains("COVERING INDEX index_articles_publishedAt_id_status_readAt") })
        assertTrue(pageAllPlan.none { it.contains("USE TEMP B-TREE") })

        val perFeedCountsPlan = explainPlan(
            db,
            "SELECT feedId, COUNT(*) FROM articles WHERE status IS NULL OR status != 'READ' GROUP BY feedId"
        )
        assertTrue(perFeedCountsPlan.any { it.contains("COVERING INDEX index_articles_feedId_status") })

        val feedCountsPlan = explainPlan(
            db,
            "SELECT SUM(CASE WHEN status IS NULL OR status != 'READ' THEN 1 ELSE 0 END) FROM articles WHERE feedId = 1"
        )
        assertTrue(feedCountsPlan.any { it.contains("COVERING INDEX index_articles_feedId_status") })
    }

    private fun explainPlan(db: SupportSQLiteDatabase, sql: String): List<String> =
        db.query("EXPLAIN QUERY PLAN $sql").use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("detail")))
            }
        }

    private fun queryInt(db: SupportSQLiteDatabase, sql: String): Int =
        db.query(sql).use { cursor ->
            check(cursor.moveToFirst())
            cursor.getInt(0)
        }

    private fun queryString(db: SupportSQLiteDatabase, sql: String): String =
        db.query(sql).use { cursor ->
            check(cursor.moveToFirst())
            cursor.getString(0)
        }
}

internal class ScopedFtsTriggersTestApplication : Application()
