package com.hiosdra.hreader.core.application.history

import java.time.Duration
import java.time.Instant

val READING_IDLE_CAP: Duration = Duration.ofSeconds(60)

class ReadingSessionTracker(
    private val elapsedMillis: () -> Long = { System.nanoTime() / 1_000_000 },
    private val now: () -> Instant = Instant::now,
    private val idleCap: Duration = READING_IDLE_CAP
) {
    private var active: ActiveSession? = null
    private var paused = false

    val activeEntryId: Long?
        get() = active?.entryId

    fun open(entryId: Long, source: ArticleOpenSource): ReadingSession? {
        if (active?.entryId == entryId) return null
        val finished = close()
        active = ActiveSession(
            entryId = entryId,
            source = source,
            startedAt = now(),
            lastActivityMillis = if (paused) null else elapsedMillis()
        )
        return finished
    }

    fun recordProgress(entryId: Long, progress: Float) {
        val session = active?.takeIf { it.entryId == entryId } ?: return
        session.accrue()
        session.observe(progress.coerceIn(0f, 1f))
    }

    fun pause() {
        paused = true
        val session = active ?: return
        session.accrue()
        session.lastActivityMillis = null
    }

    fun resume() {
        paused = false
        val session = active ?: return
        if (session.lastActivityMillis == null) session.lastActivityMillis = elapsedMillis()
    }

    fun checkpoint(): ReadingSession? {
        val session = active ?: return null
        session.accrue()
        return session.snapshot()
    }

    fun close(): ReadingSession? {
        val finished = checkpoint()
        active = null
        return finished
    }

    private inner class ActiveSession(
        val entryId: Long,
        val source: ArticleOpenSource,
        val startedAt: Instant,
        var lastActivityMillis: Long?
    ) {
        var activeMillis = 0L
        var startProgress: Float? = null
        var maxProgress = 0f
        var endProgress = 0f

        fun accrue() {
            val last = lastActivityMillis ?: return
            val current = elapsedMillis()
            activeMillis += (current - last).coerceIn(0L, idleCap.toMillis())
            lastActivityMillis = current
        }

        fun snapshot() = ReadingSession(
            entryId = entryId,
            source = source,
            startedAt = startedAt,
            endedAt = now(),
            activeDuration = Duration.ofMillis(activeMillis),
            startProgress = startProgress ?: 0f,
            maxProgress = maxProgress,
            endProgress = endProgress
        )

        fun observe(progress: Float) {
            if (startProgress == null) startProgress = progress
            maxProgress = maxOf(maxProgress, progress)
            endProgress = progress
        }
    }
}
