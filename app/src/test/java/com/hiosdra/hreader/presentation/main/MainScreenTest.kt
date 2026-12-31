package com.hiosdra.hreader.presentation.main

import com.hiosdra.hreader.presentation.text.UiText
import com.hiosdra.hreader.presentation.assertControlsAreAccessible
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.navigation.NavController
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.sync.SyncOperationState
import com.hiosdra.hreader.core.domain.model.ArticleListEntry
import com.hiosdra.hreader.core.domain.model.ArticleListItem
import com.hiosdra.hreader.core.domain.model.ArticleListQuery
import com.hiosdra.hreader.core.domain.model.Feed
import com.hiosdra.hreader.presentation.navigation.Routes
import com.hiosdra.hreader.presentation.theme.HReaderTheme
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = MainScreenTestApplication::class, sdk = [35])
class MainScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `empty unread list offers to show all articles`() {
        val viewModel = viewModel(MainUiState(showReadArticles = false, readCount = 1))
        setContent(viewModel)
        val context = RuntimeEnvironment.getApplication()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(
            context.getString(R.string.main_all_caught_up)
        ).assertIsDisplayed()
        composeTestRule.onNodeWithText(
            context.getString(R.string.main_show_all_from_empty)
        ).performClick()

        verify(exactly = 1) { viewModel.setShowReadArticles(true) }
        verify(exactly = 1) { viewModel.updateSearchQuery("") }
    }

    @Test
    fun `completed sync does not show first sync state`() {
        val viewModel = viewModel(
            MainUiState(
                readCount = 1,
                syncState = SyncOperationState.RUNNING,
                hasCompletedSync = true
            )
        )
        setContent(viewModel)
        val context = RuntimeEnvironment.getApplication()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(
            context.getString(R.string.main_all_caught_up)
        ).assertIsDisplayed()
        composeTestRule.onNodeWithText(
            context.getString(R.string.notification_sync_text)
        ).assertIsDisplayed()
        composeTestRule.onAllNodesWithText(
            context.getString(R.string.main_syncing_first_time)
        ).assertCountEquals(0)
    }

    @Test
    fun `running sync before first success shows first sync state`() {
        val viewModel = viewModel(MainUiState(syncState = SyncOperationState.RUNNING))
        setContent(viewModel)
        val context = RuntimeEnvironment.getApplication()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(
            context.getString(R.string.main_syncing_first_time)
        ).assertIsDisplayed()
    }

    @Test
    fun `failed sync shows retry action`() {
        val retries = AtomicInteger()
        val viewModel = viewModel(
            MainUiState(
                isOnline = false,
                syncState = SyncOperationState.FAILED
            )
        )
        every { viewModel.refreshFromNetwork() } answers { retries.incrementAndGet() }
        setContent(viewModel)
        val context = RuntimeEnvironment.getApplication()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(
            context.getString(R.string.error_refresh_articles)
        ).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.action_retry)).performClick()

        assertEquals(1, retries.get())
    }

    @Test
    fun `offline banner can be dismissed without changing offline state`() {
        val viewModel = viewModel(MainUiState(isOnline = false))
        setContent(viewModel)
        val context = RuntimeEnvironment.getApplication()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(
            context.getString(R.string.main_offline_banner)
        ).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(
            context.getString(R.string.action_dismiss)
        ).performClick()

        composeTestRule.onAllNodesWithText(
            context.getString(R.string.main_offline_banner)
        ).assertCountEquals(0)
    }

    @Test
    fun `article click uses requested feed while query update is pending`() {
        val articleId = 42L
        val oldQuery = ArticleListQuery(
            feedId = 1L,
            sessionStart = Instant.ofEpochMilli(123L)
        )
        val viewModel = viewModel(
            state = MainUiState(),
            articles = PagingData.from(
                listOf(
                    ArticleListItem.Article(
                        ArticleListEntry(
                            id = articleId,
                            title = "Probe article",
                            preview = null,
                            author = null,
                            publishedAt = Instant.ofEpochSecond(articleId),
                            feed = Feed(1L, "Feed", null, "https://example.com/feed"),
                            imageUrl = null
                        )
                    )
                )
            )
        )
        every { viewModel.currentQuery() } returns oldQuery
        val navController = mockk<NavController>(relaxed = true)
        setContent(viewModel, feedId = 2L, navController = navController)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Probe article").performClick()

        val route = io.mockk.slot<String>()
        verify(exactly = 1) { navController.navigate(capture(route)) }
        assertTrue(route.captured.startsWith("article?feedId=2&startId=42&includeRead=false&session="))
        assertNotEquals(
            Routes.article(
                feedId = oldQuery.feedId,
                startArticleId = articleId,
                includeRead = oldQuery.includeRead,
                sessionStartMillis = oldQuery.sessionStart.toEpochMilli()
            ),
            route.captured
        )
    }

    @Test
    fun `source name is shown only when the list mixes sources`() {
        val articles = PagingData.from(listOf<ArticleListItem>(probeArticle()))
        val feedId = mutableStateOf<Long?>(null)
        val viewModel = viewModel(MainUiState(), articles)
        composeTestRule.setContent {
            HReaderTheme {
                MainScreen(mockk(relaxed = true), {}, feedId = feedId.value, viewModel = viewModel)
            }
        }
        composeTestRule.onNodeWithText("Probe source", substring = true).assertIsDisplayed()

        composeTestRule.runOnIdle { feedId.value = 1L }
        composeTestRule.onAllNodesWithText("Probe source", substring = true).assertCountEquals(0)
        composeTestRule.onNodeWithText("Probe article", substring = true).assertIsDisplayed()
    }

    @Test
    fun `pulling the list while offline asks for a refresh`() {
        val viewModel = viewModel(
            MainUiState(isOnline = false),
            PagingData.from(listOf<ArticleListItem>(probeArticle()))
        )
        setContent(viewModel)
        composeTestRule.onNodeWithText("Probe article", substring = true).performTouchInput {
            swipeDown(startY = 0f, endY = 1500f)
        }
        composeTestRule.waitForIdle()
        verify(exactly = 1) { viewModel.refreshFromNetwork() }
    }

    @Test
    fun `a refresh that has to wait says so once`() {
        val message = RuntimeEnvironment.getApplication().getString(R.string.main_refresh_waits_for_offline)
        val state = MutableStateFlow(MainUiState(notice = UiText.Resource(R.string.main_refresh_waits_for_offline)))
        val viewModel = viewModel(state.value)
        every { viewModel.uiState } returns state
        every { viewModel.dismissNotice() } answers { state.update { it.copy(notice = null) } }
        setContent(viewModel)

        composeTestRule.onNodeWithText(message).assertIsDisplayed()
        composeTestRule.mainClock.advanceTimeBy(10_000L)
        composeTestRule.onNodeWithText(message).assertDoesNotExist()
        verify(exactly = 1) { viewModel.dismissNotice() }
    }

    @Test
    fun `the list stays usable with the largest system font`() {
        val viewModel = viewModel(
            MainUiState(readCount = 1),
            PagingData.from(listOf<ArticleListItem>(probeArticle()))
        )
        setContent(viewModel, fontScale = 2f)

        val application = RuntimeEnvironment.getApplication()
        composeTestRule.assertControlsAreAccessible()
        composeTestRule.onNodeWithText("Probe article", substring = true).assertIsDisplayed()
        listOf(R.string.main_feeds, R.string.action_search, R.string.action_refresh, R.string.action_more).forEach {
            composeTestRule.onNodeWithContentDescription(application.getString(it)).assertIsDisplayed()
        }
    }

    @Test
    fun `the source count opens the other sources instead of the article`() {
        val shown = mutableListOf<Long>()
        val navController = mockk<NavController>(relaxed = true)
        val article = probeArticle().let { it.copy(entry = it.entry.copy(relatedStoryCount = 2)) }
        val viewModel = viewModel(MainUiState(readCount = 1), PagingData.from(listOf<ArticleListItem>(article)))
        setContent(viewModel, navController = navController, fontScale = 2f, onShowRelatedSources = shown::add)
        composeTestRule.assertControlsAreAccessible()

        composeTestRule.onNodeWithContentDescription(
            RuntimeEnvironment.getApplication().resources
                .getQuantityString(R.plurals.article_show_related_sources, 2, 2)
        ).assertTouchHeightIsEqualTo(48.dp).performClick()

        assertEquals(listOf(7L), shown)
        verify(exactly = 0) { navController.navigate(any<String>()) }
    }

    @Test
    fun `closing the search returns to the same place on the list`() {
        val articles = (1L..40L).map { probeArticle(id = it, title = "Article number $it.") }
        val state = MutableStateFlow(MainUiState(readCount = 1))
        val viewModel = viewModel(state.value, PagingData.from(articles))
        every { viewModel.uiState } returns state
        every { viewModel.updateSearchQuery("") } answers { state.update { it.copy(searchQuery = "") } }
        every { viewModel.searchResults } returns flowOf(PagingData.from(articles.drop(29).take(1)))
        setContent(viewModel)
        composeTestRule.onNode(hasScrollToIndexAction()).performScrollToIndex(10)
        val shown = articles.map { it.entry.title }.first(::isDisplayed)

        state.update { it.copy(searchQuery = "30") }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Article number 30.", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText(shown, substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription(
            RuntimeEnvironment.getApplication().getString(R.string.main_close_search)
        ).performClick()
        composeTestRule.waitForIdle()

        assertEquals(shown, articles.map { it.entry.title }.first(::isDisplayed))
        assertNotEquals("Article number 1.", shown)
    }

    private fun isDisplayed(title: String): Boolean =
        composeTestRule.onAllNodesWithText(title, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun probeArticle(id: Long = 7L, title: String = "Probe article") = ArticleListItem.Article(
        ArticleListEntry(
            id = id,
            title = title,
            preview = null,
            author = null,
            publishedAt = Instant.ofEpochSecond(id),
            feed = Feed(1L, "Probe source", null, "https://example.com/feed"),
            imageUrl = null
        )
    )

    private fun viewModel(
        state: MainUiState,
        articles: PagingData<ArticleListItem> = PagingData.from(
            data = emptyList(),
            sourceLoadStates = LoadStates(
                refresh = LoadState.NotLoading(endOfPaginationReached = true),
                prepend = LoadState.NotLoading(endOfPaginationReached = true),
                append = LoadState.NotLoading(endOfPaginationReached = true)
            )
        )
    ): MainViewModel =
        mockk<MainViewModel>(relaxed = true).also {
            every { it.uiState } returns MutableStateFlow(state)
            every { it.articles } returns flowOf(articles)
            every { it.searchResults } returns flowOf(articles)
        }

    private fun setContent(
        viewModel: MainViewModel,
        feedId: Long? = null,
        navController: NavController = mockk(relaxed = true),
        fontScale: Float = 1f,
        onShowRelatedSources: (Long) -> Unit = {}
    ) {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                HReaderTheme {
                    MainScreen(
                        navController = navController,
                        onOpenSubscriptions = {},
                        feedId = feedId,
                        viewModel = viewModel,
                        onShowRelatedSources = onShowRelatedSources
                    )
                }
            }
        }
    }
}

internal class MainScreenTestApplication : Application()
