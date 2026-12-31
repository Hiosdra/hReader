package com.hiosdra.hreader.adapter.persistence.room

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleContentDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleHistorySourceDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleCredibilityDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleImageDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleAiOverviewDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleAiSummaryDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleMaintenanceDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleMutationDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticlePageSnapshotDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleQueryDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleReadingPositionDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleRecordDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleRetentionDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleStatsDao
import com.hiosdra.hreader.adapter.persistence.room.dao.ArticleStoryDao
import com.hiosdra.hreader.adapter.persistence.room.dao.FeedBoilerplateDao
import com.hiosdra.hreader.adapter.persistence.room.dao.FeedDao
import com.hiosdra.hreader.adapter.persistence.room.dao.SyncStagingDao
import com.hiosdra.hreader.adapter.persistence.room.dao.PendingChangeDao
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleContent
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEmbedding
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleStoryLink
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleCredibility
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleFts
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleImage
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleImageManifest
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleAiOverview
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleAiSummary
import com.hiosdra.hreader.adapter.persistence.room.entity.FeedEntity
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticlePageSnapshot
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleReadingPosition
import com.hiosdra.hreader.adapter.persistence.room.entity.StagedArticle
import com.hiosdra.hreader.adapter.persistence.room.entity.SyncRun
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleTriageEntity

@Database(
    entities = [
        ArticleEntity::class,
        ArticleFts::class,
        FeedEntity::class,
        ArticleContent::class,
        ArticleImage::class,
        ArticleImageManifest::class,
        ArticleCredibility::class,
        ArticleAiOverview::class,
        ArticleAiSummary::class,
        ArticlePageSnapshot::class,
        ArticleReadingPosition::class,
        StagedArticle::class,
        SyncRun::class,
        ArticleTriageEntity::class,
        ArticleEmbedding::class,
        ArticleStoryLink::class
    ],
    version = 33
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun articleQueryDao(): ArticleQueryDao
    abstract fun articleRecordDao(): ArticleRecordDao
    abstract fun articleStatsDao(): ArticleStatsDao
    abstract fun articleMutationDao(): ArticleMutationDao
    abstract fun pendingChangeDao(): PendingChangeDao
    abstract fun articleMaintenanceDao(): ArticleMaintenanceDao
    abstract fun articleRetentionDao(): ArticleRetentionDao
    abstract fun feedDao(): FeedDao
    abstract fun articleContentDao(): ArticleContentDao
    abstract fun articleImageDao(): ArticleImageDao
    abstract fun articleCredibilityDao(): ArticleCredibilityDao
    abstract fun articleAiOverviewDao(): ArticleAiOverviewDao
    abstract fun articleAiSummaryDao(): ArticleAiSummaryDao
    abstract fun articlePageSnapshotDao(): ArticlePageSnapshotDao
    abstract fun articleReadingPositionDao(): ArticleReadingPositionDao
    abstract fun stagingDao(): SyncStagingDao
    abstract fun articleHistorySourceDao(): ArticleHistorySourceDao
    abstract fun feedBoilerplateDao(): FeedBoilerplateDao
    abstract fun articleStoryDao(): ArticleStoryDao

    companion object {
        private const val BEFORE_UPDATE_TRIGGER = "room_fts_content_sync_articles_fts_BEFORE_UPDATE"
        private const val AFTER_UPDATE_TRIGGER = "room_fts_content_sync_articles_fts_AFTER_UPDATE"
        private const val SCOPED_TRIGGER_MARKER = "UPDATE OF title, author, content, fullContent"

        val ftsTriggerCallback: Callback = object : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                installScopedFtsUpdateTriggers(db)
            }
        }

        internal fun installScopedFtsUpdateTriggers(db: SupportSQLiteDatabase) {
            if (db.isReadOnly) return
            val existingSql = db.query(
                "SELECT sql FROM sqlite_master WHERE type = 'trigger' AND name = ?",
                arrayOf(BEFORE_UPDATE_TRIGGER)
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
            if (existingSql?.contains(SCOPED_TRIGGER_MARKER) == true) return
            db.execSQL("DROP TRIGGER IF EXISTS `$BEFORE_UPDATE_TRIGGER`")
            db.execSQL("DROP TRIGGER IF EXISTS `$AFTER_UPDATE_TRIGGER`")
            db.execSQL(
                "CREATE TRIGGER `$BEFORE_UPDATE_TRIGGER` " +
                    "BEFORE UPDATE OF title, author, content, fullContent ON `articles` " +
                    "WHEN (OLD.`title` IS NOT NEW.`title` OR OLD.`author` IS NOT NEW.`author` " +
                    "OR OLD.`content` IS NOT NEW.`content` OR OLD.`fullContent` IS NOT NEW.`fullContent`) " +
                    "BEGIN DELETE FROM `articles_fts` WHERE `docid`=OLD.`rowid`; END"
            )
            db.execSQL(
                "CREATE TRIGGER `$AFTER_UPDATE_TRIGGER` " +
                    "AFTER UPDATE OF title, author, content, fullContent ON `articles` " +
                    "WHEN (OLD.`title` IS NOT NEW.`title` OR OLD.`author` IS NOT NEW.`author` " +
                    "OR OLD.`content` IS NOT NEW.`content` OR OLD.`fullContent` IS NOT NEW.`fullContent`) " +
                    "BEGIN INSERT INTO `articles_fts`(`docid`, `title`, `author`, `content`, `fullContent`) " +
                    "VALUES (NEW.`rowid`, NEW.`title`, NEW.`author`, NEW.`content`, NEW.`fullContent`); END"
            )
        }
    }
}
