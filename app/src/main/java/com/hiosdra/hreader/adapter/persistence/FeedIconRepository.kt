package com.hiosdra.hreader.adapter.persistence

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.hiosdra.hreader.adapter.network.HttpStatusException
import com.hiosdra.hreader.adapter.persistence.room.dao.FeedDao
import com.hiosdra.hreader.core.application.port.out.FeedBackend
import com.hiosdra.hreader.core.application.port.out.FeedIconStore
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import retrofit2.HttpException

private const val ICON_SUFFIX = ".png"
private const val MISSING_SUFFIX = ".none"
private const val MAX_ICON_PIXELS = 96
private const val MAX_SOURCE_PIXELS = 4_000_000L
private const val CONCURRENT_DOWNLOADS = 4
private val ICON_GONE = setOf(404, 410)
private val ICON_LIFETIME: Duration = Duration.ofDays(30)
private val MISSING_LIFETIME: Duration = Duration.ofDays(7)

internal class FeedIconRepository(
    private val directory: File,
    private val feeds: FeedDao,
    private val backend: FeedBackend,
    scope: CoroutineScope,
    private val clock: Clock = Clock.systemUTC()
) : FeedIconStore {
    private val stored = MutableStateFlow<Map<Long, String>>(emptyMap())
    override val icons: StateFlow<Map<Long, String>> = stored.asStateFlow()

    private val filesMutex = Mutex()
    private var generation = 0

    init {
        scope.launch(Dispatchers.IO) { filesMutex.withLock { publish() } }
    }

    override suspend fun refresh(): Unit = withContext(Dispatchers.IO) {
        val startedIn = filesMutex.withLock { generation }
        val feedIds = feeds.getAllIds().toSet()
        filesMutex.withLock { removeUnsubscribed(feedIds) }
        val due = feedIds.filter(::needsDownload)
        if (due.isEmpty()) return@withContext
        val sources = backend.getFeedIconSources()
        val downloads = Semaphore(CONCURRENT_DOWNLOADS)
        coroutineScope {
            due.groupBy(sources::get).map { (source, ids) ->
                async { downloads.withPermit { download(source, ids, startedIn) } }
            }.awaitAll()
        }
        filesMutex.withLock { publish() }
    }

    override suspend fun clear(): Unit = withContext(Dispatchers.IO) {
        filesMutex.withLock {
            generation++
            directory.listFiles()?.forEach(File::delete)
            publish()
        }
    }

    private suspend fun download(source: String?, feedIds: List<Long>, startedIn: Int) {
        val icon = try {
            source?.let { backend.fetchFeedIcon(it) }?.let(::decodeFeedIcon)
        } catch (error: HttpException) {
            if (error.code() !in ICON_GONE) return
            null
        } catch (error: HttpStatusException) {
            if (error.statusCode !in ICON_GONE) return
            null
        } catch (_: IOException) {
            return
        }
        filesMutex.withLock {
            if (generation == startedIn) feedIds.forEach { save(it, icon) }
        }
    }

    private fun save(feedId: Long, icon: Bitmap?) {
        directory.mkdirs()
        if (icon == null) {
            if (!iconFile(feedId).exists()) missingFile(feedId).writeBytes(ByteArray(0)) else iconFile(feedId).touch()
            return
        }
        icon.writePng(iconFile(feedId))
        missingFile(feedId).delete()
    }

    private fun needsDownload(feedId: Long): Boolean =
        !iconFile(feedId).isYoungerThan(ICON_LIFETIME) && !missingFile(feedId).isYoungerThan(MISSING_LIFETIME)

    private fun File.isYoungerThan(lifetime: Duration): Boolean =
        exists() && clock.millis() - lastModified() < lifetime.toMillis()

    private fun File.touch() = setLastModified(clock.millis())

    private fun removeUnsubscribed(feedIds: Set<Long>) {
        directory.listFiles().orEmpty()
            .filter { it.nameWithoutExtension.toLongOrNull() !in feedIds }
            .forEach(File::delete)
        publish()
    }

    private fun publish() {
        stored.value = directory.listFiles().orEmpty()
            .filter { it.name.endsWith(ICON_SUFFIX) }
            .mapNotNull { file -> file.nameWithoutExtension.toLongOrNull()?.let { it to file.path } }
            .toMap()
    }

    private fun iconFile(feedId: Long) = File(directory, "$feedId$ICON_SUFFIX")

    private fun missingFile(feedId: Long) = File(directory, "$feedId$MISSING_SUFFIX")
}

internal fun decodeFeedIcon(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val size = maxOf(bounds.outWidth, bounds.outHeight)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    if (bounds.outWidth.toLong() * bounds.outHeight > MAX_SOURCE_PIXELS) return null
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val scaled = if (size <= MAX_ICON_PIXELS) {
        decoded
    } else {
        Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * MAX_ICON_PIXELS / size).coerceAtLeast(1),
            (decoded.height * MAX_ICON_PIXELS / size).coerceAtLeast(1),
            true
        )
    }
    return if (scaled.needsPlate()) scaled.onPlate() else scaled
}
