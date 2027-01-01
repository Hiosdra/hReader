package com.hiosdra.hreader.adapter.backend.demo

import android.app.Application
import com.hiosdra.hreader.adapter.backend.common.ServerConfig
import com.hiosdra.hreader.core.application.port.out.BackendPreferences
import com.hiosdra.hreader.core.application.port.out.StoryStore
import com.hiosdra.hreader.core.application.settings.BackendConfiguration
import com.hiosdra.hreader.core.domain.model.ArticleStatus
import com.hiosdra.hreader.core.domain.model.BackendType
import com.hiosdra.hreader.core.domain.model.FeedContentMode
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Clock

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class DemoFeedBackendTest {
    private val state = RuntimeEnvironment.getApplication().getSharedPreferences("demo", 0)
    private val backend = DemoFeedBackend(state, Clock.systemUTC())

    @org.junit.Before
    fun resetDemo() = kotlinx.coroutines.runBlocking { backend.reset() }

    @Test
    fun pagesAndRefreshDeliverDistinctOfflineStories() = runTest {
        val first = backend.getUnreadEntries(17)
        val rest = backend.getUnreadEntries(cursor = first.cursor)
        val articles = first.entries + rest.entries
        assertEquals(90, articles.map { it.id }.distinct().size)
        assertEquals(10, backend.getFeeds().size)
        assertTrue(articles.all { it.feed.contentMode == FeedContentMode.FEED_ONLY })
        assertEquals(90, backend.getUnreadCounts().values.sum())
        assertTrue(articles.all { it.content.orEmpty().contains("<svg") && it.url.startsWith("https://demo.invalid/") })
        assertEquals(91, backend.getUnreadEntries().entries.size)
        repeat(12) { backend.getUnreadEntries() }
        assertEquals(100, backend.getRecentEntries().entries.map { it.title }.distinct().size)
        val stories = mockk<StoryStore>(relaxed = true)
        backend.linkStories(stories)
        coVerify { stories.replaceLinks(any(), match { it.size == 20 && it.groupBy { link -> link.storyId }.size == 10 }) }
    }

    @Test
    fun paginationSkipsHiddenFeedsAndReadItemsWithoutLosingTheLastPage() = runTest {
        backend.deleteFeed(10)
        backend.updateEntriesStatus(listOf(1L, 2L), ArticleStatus.READ)
        val first = backend.getUnreadEntries(40)
        val second = backend.getUnreadEntries(40, checkNotNull(first.cursor))
        assertEquals(39, second.entries.size)
        assertEquals(null, second.cursor)
        assertEquals(79, backend.getUnreadCounts().values.sum())
        assertEquals(79, (first.entries + second.entries).map { it.id }.distinct().size)
        assertEquals(null, backend.fetchFullContent(10L))
        assertEquals(second.entries.last().content, backend.fetchFullContent(second.entries.last().id))
    }

    @Test
    fun readStateSurvivesRecreationUntilLeavingDemo() = runTest {
        val prefs = mockk<BackendPreferences>(relaxed = true)
        val real = BackendConfiguration(BackendType.FRESHRSS)
        every { prefs.getBackendConfiguration() } returns real
        val config = ServerConfig(prefs, backend::reset)
        val owner = config.cacheOwnerKey()
        config.commitBackendConfiguration(BackendConfiguration(BackendType.DEMO))
        assertTrue(config.isComplete())
        assertNotEquals(owner, config.cacheOwnerKey())
        backend.getUnreadEntries()
        backend.updateEntriesStatus(listOf(1L), ArticleStatus.READ)
        backend.renameFeed(1, "Changed")
        val reopened = DemoFeedBackend(state, Clock.systemUTC())
        assertEquals("Changed", reopened.getFeeds().first().title)
        assertFalse(reopened.getUnreadEntries().entries.any { it.id == 1L })
        config.commitBackendConfiguration(real)
        assertEquals(owner, config.cacheOwnerKey())
        assertEquals(90, reopened.getUnreadCounts().values.sum())
        assertEquals(demoFeeds, reopened.getFeeds())
    }
}
