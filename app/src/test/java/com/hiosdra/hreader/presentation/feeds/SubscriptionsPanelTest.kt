package com.hiosdra.hreader.presentation.feeds

import com.hiosdra.hreader.presentation.assertControlsAreAccessible
import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import com.hiosdra.hreader.R
import org.robolectric.RuntimeEnvironment
import com.hiosdra.hreader.core.application.port.out.NetworkStatus
import com.hiosdra.hreader.core.domain.model.Feed
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class SubscriptionsPanelTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun demoOmitsRemoteSubscriptionActionsAndOfflineWarning() {
        val context = RuntimeEnvironment.getApplication()
        val feed = Feed(1L, "Harbour Times", "https://demo.invalid", "https://demo.invalid/feed")
        val model = mockk<FeedsViewModel>(relaxed = true)
        val feeds = listOf(feed)
        every { model.uiState } returns MutableStateFlow(
            FeedsUiState(isDemo = true, feeds = feeds, filteredFeeds = feeds)
        )
        val network = mockk<NetworkStatus>()
        every { network.isOnline } returns MutableStateFlow(false)
        compose.setContent {
            SubscriptionsPanel(null, true, {}, {}, {}, viewModel = model, networkStatus = network)
        }
        compose.onNodeWithText(feed.title).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.feeds_add_subscription)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.feeds_offline_changes)).assertDoesNotExist()
    }

    @Test
    fun `search waits for a tap when feeds arrive after opening and when reopening`() {
        val visible = mutableStateOf(true)
        val state = MutableStateFlow(FeedsUiState(isLoading = true))
        val model = mockk<FeedsViewModel>(relaxed = true)
        every { model.uiState } returns state
        val network = mockk<NetworkStatus>()
        every { network.isOnline } returns MutableStateFlow(true)
        compose.setContent {
            SubscriptionsPanel(null, visible.value, {}, {}, {}, viewModel = model, networkStatus = network)
        }
        compose.assertControlsAreAccessible()
        val feeds = listOf(Feed(1L, "Feed", null, "https://example.com/feed"))
        compose.runOnIdle { state.value = FeedsUiState(feeds = feeds, filteredFeeds = feeds) }
        val search = compose.onNode(hasSetTextAction())
        search.assertIsNotFocused().performClick().assertIsFocused()
        compose.runOnIdle { visible.value = false }
        compose.runOnIdle { visible.value = true }
        search.assertIsNotFocused()
    }
}
