package com.hiosdra.hreader.adapter.persistence

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.hiosdra.hreader.adapter.network.HttpStatusException
import com.hiosdra.hreader.adapter.persistence.room.dao.FeedDao
import com.hiosdra.hreader.core.application.port.out.FeedBackend
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FeedIconRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val feeds = mockk<FeedDao>()
    private val backend = mockk<FeedBackend>()

    private fun icon(size: Int): ByteArray = ByteArrayOutputStream().also { output ->
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            .apply { eraseColor(Color.RED) }
            .compress(Bitmap.CompressFormat.PNG, 100, output)
    }.toByteArray()

    private fun TestScope.repository(clock: Clock = Clock.systemUTC()) =
        FeedIconRepository(folder.root, feeds, backend, backgroundScope, clock)

    @Test
    fun iconsAreStoredOnceAndScaledDown() = runTest {
        coEvery { feeds.getAllIds() } returns listOf(1L, 2L)
        coEvery { backend.getFeedIconSources() } returns mapOf(1L to "a")
        coEvery { backend.fetchFeedIcon("a") } returns icon(400)
        val repository = repository()

        repository.refresh()
        repository.refresh()

        assertEquals(setOf(1L), repository.icons.value.keys)
        assertEquals(96, BitmapFactory.decodeFile(repository.icons.value.getValue(1L)).width)
        coVerify(exactly = 1) { backend.fetchFeedIcon("a") }
        coVerify(exactly = 1) { backend.getFeedIconSources() }
    }

    @Test
    fun aMissingIconIsAskedForAgainAfterAWeek() = runTest {
        coEvery { feeds.getAllIds() } returns listOf(1L)
        coEvery { backend.getFeedIconSources() } returns mapOf(1L to "a")
        coEvery { backend.fetchFeedIcon("a") } throws HttpStatusException(404, null)
        repository().refresh()
        repository().refresh()
        coVerify(exactly = 1) { backend.fetchFeedIcon("a") }

        coEvery { backend.fetchFeedIcon("a") } returns icon(16)
        val later = Clock.fixed(Instant.now().plus(Duration.ofDays(8)), ZoneOffset.UTC)
        val repository = repository(later)
        repository.refresh()
        assertEquals(setOf(1L), repository.icons.value.keys)
    }

    @Test
    fun aFailedConnectionIsRetriedNextTime() = runTest {
        coEvery { feeds.getAllIds() } returns listOf(1L)
        coEvery { backend.getFeedIconSources() } returns mapOf(1L to "a")
        coEvery { backend.fetchFeedIcon("a") } throws IOException("offline")
        repository().refresh()
        assertTrue(folder.root.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun anIconFromTheServerLeftBehindIsNotKept() = runTest {
        val requested = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<ByteArray>()
        coEvery { feeds.getAllIds() } returns listOf(1L)
        coEvery { backend.getFeedIconSources() } returns mapOf(1L to "a")
        coEvery { backend.fetchFeedIcon("a") } coAnswers {
            requested.complete(Unit)
            answer.await()
        }
        val repository = repository()
        val refresh = launch { repository.refresh() }
        requested.await()
        repository.clear()
        answer.complete(icon(16))
        refresh.join()

        assertTrue(repository.icons.value.isEmpty())
        assertTrue(folder.root.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun iconsOfRemovedFeedsAreDeleted() = runTest {
        File(folder.root, "9.png").writeBytes(icon(16))
        coEvery { feeds.getAllIds() } returns emptyList()
        val repository = repository()
        repository.refresh()
        assertTrue(folder.root.listFiles().orEmpty().isEmpty())
    }
}
