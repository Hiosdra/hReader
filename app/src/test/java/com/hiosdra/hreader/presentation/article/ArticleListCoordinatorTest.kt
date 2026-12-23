package com.hiosdra.hreader.presentation.article

import android.app.Application
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.port.out.ArticleListWindow
import com.hiosdra.hreader.core.application.port.out.ListDirection
import com.hiosdra.hreader.core.application.usecase.article.ArticleReaderUseCase
import com.hiosdra.hreader.core.domain.model.ArticleListQuery
import com.hiosdra.hreader.core.domain.model.Entry
import com.hiosdra.hreader.core.domain.model.Feed
import com.hiosdra.hreader.presentation.text.UiText
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

private const val TOTAL = 800L

@RunWith(RobolectricTestRunner::class)
@Config(application = ArticleListCoordinatorTestApplication::class, sdk = [35])
class ArticleListCoordinatorTest {
    @get:Rule val compose = createComposeRule()
    private val reader = mockk<ArticleReaderUseCase>(relaxed = true)
    private val state = MutableStateFlow(ArticleUiState())
    private val navigation get() = state.value.navigation
    private val coordinator = ArticleListCoordinator(reader, state, CoroutineScope(Dispatchers.Unconfined)) {}

    init {
        every { reader.observeArticles(any()) } answers { flowOf(firstArg<List<Long>>().map(::entry)) }
        coEvery { reader.getArticleListWindow(any(), any(), any()) } answers {
            val id = secondArg<Long>()
            val ids = ((id - 50).coerceAtLeast(1)..(id + 50).coerceAtMost(TOTAL)).toList()
            ArticleListWindow(ids, TOTAL.toInt(), (ids.first() - 1).toInt(), ids.indexOf(id))
        }
        coEvery { reader.getListNeighbours(any(), any(), any(), any()) } answers {
            val id = secondArg<Long>()
            when (thirdArg<ListDirection>()) {
                ListDirection.AFTER -> ((id + 1)..(id + 50).coerceAtMost(TOTAL)).toList()
                ListDirection.BEFORE -> ((id - 50).coerceAtLeast(1)..<id).toList()
            }
        }
    }

    @Test
    fun `reading on reaches the end of the list and back`() {
        open(1L)
        for (id in 1L..TOTAL) assertShowing(id).also { step(1) }
        assertTrue(navigation.entries.size <= 300)
        for (id in TOTAL downTo 1L) assertShowing(id).also { step(-1) }
    }

    @Test
    fun `picks are read in their own order`() {
        open(5L, listOf(9L, 5L, 7L))
        assertEquals(listOf(9L, 5L, 7L), navigation.entries.map { it.id })
        assertEquals(1, navigation.currentIndex)
        assertEquals(2, navigation.currentListPosition)
        assertEquals(3, navigation.listSize)
    }

    @Test
    fun `an article that is gone is reported instead of showing another one`() {
        coEvery { reader.getArticleListWindow(any(), any(), any()) } returns ArticleListWindow(emptyList(), 0, 0, 0)
        open(5L)
        assertEquals(UiText.Resource(R.string.article_no_longer_available), navigation.error)
        assertTrue(navigation.entries.isEmpty())

        every { reader.observeArticles(any()) } returns flowOf(listOf(entry(9L)))
        open(5L, listOf(9L, 5L))
        assertEquals(UiText.Resource(R.string.article_no_longer_available), navigation.error)
        assertTrue(navigation.entries.isEmpty())
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Test
    fun `earlier articles joining the pager do not move the open one`() {
        open(400L)
        lateinit var pager: PagerState
        compose.setContent {
            val ui by state.collectAsState()
            val entries = ui.navigation.entries
            pager = rememberPagerState(ui.navigation.currentIndex) { entries.size }
            HorizontalPager(pager, key = { entries.getOrNull(it)?.id ?: "page-$it" }) { page ->
                Text("Article ${entries[page].id}")
            }
        }
        compose.runOnIdle { runBlocking(Dispatchers.Unconfined) { pager.requestScrollToPage(5) } }
        compose.waitForIdle()
        val open = navigation.entries[5].id
        compose.runOnIdle { select(5) }
        compose.waitForIdle()

        assertEquals(open, navigation.entries[navigation.currentIndex].id)
        assertTrue(navigation.currentIndex > 5)
        assertEquals(navigation.currentIndex, pager.settledPage)
        compose.onNodeWithTextExists("Article $open")
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onNodeWithTextExists(text: String) {
        onNode(androidx.compose.ui.test.hasText(text)).assertExists()
    }

    private fun open(id: Long, articleIds: List<Long> = emptyList()) =
        coordinator.open(ArticleListSource(ArticleListQuery(), id, articleIds))

    private fun step(by: Int) {
        val next = navigation.currentIndex + by
        if (next in navigation.entries.indices) select(next)
    }

    private fun select(index: Int) {
        state.update { it.copy(navigation = it.navigation.selectIndex(index)) }
        coordinator.extendAround(index)
    }

    private fun assertShowing(id: Long) {
        assertEquals(id, navigation.entries[navigation.currentIndex].id)
        assertEquals(id.toInt(), navigation.currentListPosition)
    }

    private fun entry(id: Long) = Entry(
        id = id,
        title = "Article $id",
        author = null,
        url = "https://example.com/$id",
        publishedAt = Instant.ofEpochSecond(id),
        content = null,
        feed = Feed(1L, "Feed", null, "https://example.com/feed"),
        readingTime = null
    )
}

internal class ArticleListCoordinatorTestApplication : Application()
