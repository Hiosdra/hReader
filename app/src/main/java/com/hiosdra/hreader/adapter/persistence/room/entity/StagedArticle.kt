package com.hiosdra.hreader.adapter.persistence.room.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "staged_articles", primaryKeys = ["id"])
data class StagedArticle(@Embedded val article: ArticleEntity, val muted: Boolean)

@Entity(tableName = "sync_run")
data class SyncRun(val runId: String, @PrimaryKey val slot: Int = 0)
