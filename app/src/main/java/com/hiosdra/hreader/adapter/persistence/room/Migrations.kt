package com.hiosdra.hreader.adapter.persistence.room

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE `article_credibility_v16` (
                `entryId` INTEGER NOT NULL,
                `score` REAL NOT NULL,
                `confidence` TEXT NOT NULL,
                `summary` TEXT NOT NULL,
                `reasons` TEXT NOT NULL,
                `redFlags` TEXT NOT NULL,
                `factors` TEXT NOT NULL,
                `modelId` TEXT NOT NULL,
                `analyzedAt` INTEGER NOT NULL,
                `contentTruncated` INTEGER NOT NULL,
                PRIMARY KEY(`entryId`, `modelId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `article_credibility_v16`(
                `entryId`, `score`, `confidence`, `summary`, `reasons`, `redFlags`, `factors`,
                `modelId`, `analyzedAt`, `contentTruncated`
            )
            SELECT `entryId`, `score`, `confidence`, `summary`, `reasons`, `redFlags`, `factors`,
                `modelId`, `analyzedAt`, `contentTruncated`
            FROM `article_credibility`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `article_credibility`")
        db.execSQL("ALTER TABLE `article_credibility_v16` RENAME TO `article_credibility`")

        db.execSQL(
            """
            CREATE TABLE `article_ai_overviews_v16` (
                `entryId` INTEGER NOT NULL,
                `overview` TEXT NOT NULL,
                `modelId` TEXT NOT NULL,
                `contentHash` TEXT NOT NULL,
                `generatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`entryId`, `modelId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `article_ai_overviews_v16`(
                `entryId`, `overview`, `modelId`, `contentHash`, `generatedAt`
            )
            SELECT `entryId`, `overview`, `modelId`, `contentHash`, `generatedAt`
            FROM `article_ai_overviews`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `article_ai_overviews`")
        db.execSQL("ALTER TABLE `article_ai_overviews_v16` RENAME TO `article_ai_overviews`")
    }
}

val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `articles` ADD COLUMN `leadImageUrl` TEXT")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_articles_feedId_publishedAt_id` " +
                "ON `articles` (`feedId`, `publishedAt`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_articles_starred_publishedAt_id` " +
                "ON `articles` (`starred`, `publishedAt`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_articles_status_publishedAt_id` " +
                "ON `articles` (`status`, `publishedAt`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_article_images_entryId_originalUrl` " +
                "ON `article_images` (`entryId`, `originalUrl`)"
        )

        db.query("SELECT id, enclosures FROM articles").use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow("id")
            val enclosuresIndex = cursor.getColumnIndexOrThrow("enclosures")
            while (cursor.moveToNext()) {
                val id = cursor.getString(idIndex)
                val leadImageUrl = cursor.getString(enclosuresIndex)
                    .split(ENCLOSURE_RECORD_SEPARATOR)
                    .asSequence()
                    .map { record ->
                        record.substringBefore(ENCLOSURE_FIELD_SEPARATOR) to
                            record.substringAfter(ENCLOSURE_FIELD_SEPARATOR, "")
                    }
                    .firstOrNull { (url, mimeType) ->
                        url.isNotBlank() && mimeType.startsWith("image/", ignoreCase = true)
                    }
                    ?.first
                if (leadImageUrl != null) {
                    db.execSQL(
                        "UPDATE articles SET leadImageUrl = ? WHERE id = ?",
                        arrayOf(leadImageUrl, id)
                    )
                }
            }
        }
    }
}

val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `article_contents` ADD COLUMN `allImagesPrepared` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TRIGGER IF EXISTS room_fts_content_sync_articles_fts_BEFORE_UPDATE")
        db.execSQL("DROP TRIGGER IF EXISTS room_fts_content_sync_articles_fts_BEFORE_DELETE")
        db.execSQL("DROP TRIGGER IF EXISTS room_fts_content_sync_articles_fts_AFTER_UPDATE")
        db.execSQL("DROP TRIGGER IF EXISTS room_fts_content_sync_articles_fts_AFTER_INSERT")

        db.execSQL(
            """
            CREATE TABLE `article_reading_positions_v19` (
                `articleId` TEXT NOT NULL,
                `progress` REAL NOT NULL,
                PRIMARY KEY(`articleId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `article_reading_positions_v19`(`articleId`, `progress`)
            SELECT `articleId`, `progress` FROM `article_reading_positions`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `article_reading_positions`")

        db.execSQL(
            """
            CREATE TABLE `articles_v19` (
                `id` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `author` TEXT,
                `url` TEXT NOT NULL,
                `publishedAt` INTEGER NOT NULL,
                `content` TEXT,
                `fullContent` TEXT,
                `preview` TEXT,
                `feedId` INTEGER NOT NULL,
                `readingTime` INTEGER,
                `enclosures` TEXT NOT NULL,
                `leadImageUrl` TEXT,
                `status` TEXT,
                `pendingSync` INTEGER NOT NULL,
                `readAt` INTEGER,
                `backlogFetchedAt` INTEGER,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `articles_v19`(
                `rowid`, `id`, `title`, `author`, `url`, `publishedAt`, `content`, `fullContent`,
                `preview`, `feedId`, `readingTime`, `enclosures`, `leadImageUrl`, `status`,
                `pendingSync`, `readAt`, `backlogFetchedAt`
            )
            SELECT
                `rowid`, `id`, `title`, `author`, `url`, `publishedAt`, `content`, `fullContent`,
                `preview`, `feedId`, `readingTime`, `enclosures`, `leadImageUrl`, `status`,
                `pendingSync`, `readAt`, `backlogFetchedAt`
            FROM `articles`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `articles`")
        db.execSQL("ALTER TABLE `articles_v19` RENAME TO `articles`")

        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_articles_feedId` ON `articles` (`feedId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_articles_status` ON `articles` (`status`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_articles_publishedAt` ON `articles` (`publishedAt`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_articles_pendingSync` ON `articles` (`pendingSync`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_articles_feedId_publishedAt_id` " +
                "ON `articles` (`feedId`, `publishedAt`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_articles_status_publishedAt_id` " +
                "ON `articles` (`status`, `publishedAt`, `id`)"
        )

        db.execSQL(
            """
            CREATE TABLE `article_reading_positions` (
                `articleId` TEXT NOT NULL,
                `progress` REAL NOT NULL,
                PRIMARY KEY(`articleId`),
                FOREIGN KEY(`articleId`) REFERENCES `articles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `article_reading_positions`(`articleId`, `progress`)
            SELECT `articleId`, `progress` FROM `article_reading_positions_v19`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `article_reading_positions_v19`")

        db.execSQL(
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_articles_fts_BEFORE_UPDATE " +
                "BEFORE UPDATE ON `articles` BEGIN DELETE FROM `articles_fts` " +
                "WHERE `docid`=OLD.`rowid`; END"
        )
        db.execSQL(
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_articles_fts_BEFORE_DELETE " +
                "BEFORE DELETE ON `articles` BEGIN DELETE FROM `articles_fts` " +
                "WHERE `docid`=OLD.`rowid`; END"
        )
        db.execSQL(
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_articles_fts_AFTER_UPDATE " +
                "AFTER UPDATE ON `articles` BEGIN INSERT INTO `articles_fts`" +
                "(`docid`, `title`, `author`, `content`, `fullContent`) VALUES " +
                "(NEW.`rowid`, NEW.`title`, NEW.`author`, NEW.`content`, NEW.`fullContent`); END"
        )
        db.execSQL(
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_articles_fts_AFTER_INSERT " +
                "AFTER INSERT ON `articles` BEGIN INSERT INTO `articles_fts`" +
                "(`docid`, `title`, `author`, `content`, `fullContent`) VALUES " +
                "(NEW.`rowid`, NEW.`title`, NEW.`author`, NEW.`content`, NEW.`fullContent`); END"
        )
    }
}

val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `feeds` ADD COLUMN `preloadAiOverview` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DELETE FROM `article_credibility`")
    }
}

val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE `full_sync_seen` (
                `runId` TEXT NOT NULL,
                `articleId` TEXT NOT NULL,
                PRIMARY KEY(`runId`, `articleId`)
            )
            """.trimIndent()
        )
    }
}

val MIGRATION_22_23 = object : Migration(22, 23) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `article_credibility` " +
                "ADD COLUMN `contentFingerprint` TEXT NOT NULL DEFAULT ''"
        )
    }
}

val MIGRATION_23_24 = object : Migration(23, 24) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `feeds` ADD COLUMN `autoMarkRead` INTEGER NOT NULL DEFAULT 1")
    }
}

val MIGRATION_24_25 = object : Migration(24, 25) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `feeds` ADD COLUMN `preloadAiArticleSummary` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            """
            CREATE TABLE `article_ai_summaries` (
                `entryId` INTEGER NOT NULL,
                `summary` TEXT NOT NULL,
                `modelId` TEXT NOT NULL,
                `contentHash` TEXT NOT NULL,
                `generatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`entryId`, `modelId`)
            )
            """.trimIndent()
        )
    }
}

val MIGRATION_25_26 = object : Migration(25, 26) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `article_embeddings` (
                `entryId` INTEGER NOT NULL,
                `vector` BLOB NOT NULL,
                `modelId` TEXT NOT NULL,
                `embeddedAt` INTEGER NOT NULL,
                PRIMARY KEY(`entryId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `article_story_links` (
                `entryId` INTEGER NOT NULL,
                `storyId` INTEGER NOT NULL,
                `similarity` REAL NOT NULL,
                PRIMARY KEY(`entryId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_article_story_links_storyId` ON `article_story_links` (`storyId`)"
        )
    }
}

val MIGRATION_26_27 = object : Migration(26, 27) {
    override fun migrate(db: SupportSQLiteDatabase) {
        migrateSyncTables(db)
    }
}

val MIGRATION_27_28 = object : Migration(27, 28) {
    override fun migrate(db: SupportSQLiteDatabase) {
        migrateSyncTables(db)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS article_triage (
                entryId INTEGER NOT NULL PRIMARY KEY, label TEXT NOT NULL, noiseReason TEXT,
                interestScore REAL, classifiedAt INTEGER NOT NULL, keptByUser INTEGER NOT NULL
            )
            """.trimIndent()
        )
        val hasKeptFlag = db.query("SELECT * FROM article_triage LIMIT 0").use {
            it.getColumnIndex("keptByUser") >= 0
        }
        if (!hasKeptFlag) {
            db.execSQL("ALTER TABLE article_triage ADD COLUMN keptByUser INTEGER NOT NULL DEFAULT 0")
        }
    }
}

val MIGRATION_28_29 = object : Migration(28, 29) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS saved_articles " +
                "(articleId TEXT NOT NULL PRIMARY KEY, savedAt INTEGER NOT NULL)"
        )
    }
}

val MIGRATION_29_30 = object : Migration(29, 30) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `feeds` ADD COLUMN `contentMode` TEXT")
        db.execSQL("ALTER TABLE `feeds` ADD COLUMN `crawlerChangedAt` INTEGER")
    }
}

val MIGRATION_30_31 = object : Migration(30, 31) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS saved_articles")
    }
}

val MIGRATION_31_32 = object : Migration(31, 32) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP INDEX IF EXISTS `index_articles_feedId`")
        db.execSQL("DROP INDEX IF EXISTS `index_articles_publishedAt`")
        db.execSQL("DROP INDEX IF EXISTS `index_articles_feedId_publishedAt_id`")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_articles_feedId_status` " +
                "ON `articles` (`feedId`, `status`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_articles_publishedAt_id_status_readAt` " +
                "ON `articles` (`publishedAt`, `id`, `status`, `readAt`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_articles_feedId_publishedAt_id_status_readAt` " +
                "ON `articles` (`feedId`, `publishedAt`, `id`, `status`, `readAt`)"
        )
    }
}

val MIGRATION_32_33 = object : Migration(32, 33) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `article_image_manifest` ADD COLUMN `failedAttempts` INTEGER NOT NULL DEFAULT 0")
        db.compileStatement(
            "INSERT OR IGNORE INTO `article_image_manifest` (`entryId`, `originalUrl`) VALUES (?, ?)"
        ).use { insert ->
            db.query("SELECT entryId, imageUrls FROM article_contents WHERE imageUrls LIKE '%http%'").use { contents ->
                while (contents.moveToNext()) {
                    contents.getString(1)
                        .split(IMAGE_MANIFEST_SEPARATOR)
                        .filter { it.startsWith("http://") || it.startsWith("https://") }
                        .forEach { imageUrl ->
                            insert.bindLong(1, contents.getLong(0))
                            insert.bindString(2, imageUrl)
                            insert.executeInsert()
                        }
                }
            }
        }
    }
}

private fun migrateSyncTables(db: SupportSQLiteDatabase) {
    db.execSQL("DROP TABLE IF EXISTS full_sync_seen")
    db.execSQL("CREATE TABLE IF NOT EXISTS sync_run (slot INTEGER NOT NULL PRIMARY KEY, runId TEXT NOT NULL)")
    db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS staged_articles (
            id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, author TEXT, url TEXT NOT NULL,
            publishedAt INTEGER NOT NULL, content TEXT, fullContent TEXT, preview TEXT,
            feedId INTEGER NOT NULL, readingTime INTEGER, enclosures TEXT NOT NULL, leadImageUrl TEXT,
            status TEXT, pendingSync INTEGER NOT NULL, readAt INTEGER, backlogFetchedAt INTEGER,
            muted INTEGER NOT NULL
        )
        """.trimIndent()
    )
}

val APP_MIGRATIONS = arrayOf(
    MIGRATION_15_16,
    MIGRATION_16_17,
    MIGRATION_17_18,
    MIGRATION_18_19,
    MIGRATION_19_20,
    MIGRATION_20_21,
    MIGRATION_21_22,
    MIGRATION_22_23,
    MIGRATION_23_24,
    MIGRATION_24_25,
    MIGRATION_25_26,
    MIGRATION_26_27,
    MIGRATION_27_28,
    MIGRATION_28_29,
    MIGRATION_29_30,
    MIGRATION_30_31,
    MIGRATION_31_32,
    MIGRATION_32_33
)

private const val IMAGE_MANIFEST_SEPARATOR = "\u001e"
private const val ENCLOSURE_RECORD_SEPARATOR = "\u001e"
private const val ENCLOSURE_FIELD_SEPARATOR = "\u001f"
