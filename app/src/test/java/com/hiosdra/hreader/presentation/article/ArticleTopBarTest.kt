package com.hiosdra.hreader.presentation.article

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.paywall.PaywallBypassMethod
import com.hiosdra.hreader.presentation.theme.HReaderTheme
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = ArticleTopBarTestApplication::class, sdk = [35])
class ArticleTopBarTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `top bar displays feed identity and position`() {
        val context = RuntimeEnvironment.getApplication()
        setContent()

        composeTestRule.onNodeWithText("Inbox").assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.article_position, 2, 10))
            .assertIsDisplayed()
    }

    @Test
    fun `offline web mode is exposed as disabled`() {
        val context = RuntimeEnvironment.getApplication()
        setContent(canUseWebView = false)

        composeTestRule.onNodeWithContentDescription(
            context.getString(R.string.article_web_unavailable_offline)
        ).assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun `available web mode invokes the toggle action`() {
        val toggles = AtomicInteger()
        setContent(
            canUseWebView = true,
            onToggleWebView = { toggles.incrementAndGet() }
        )

        composeTestRule.onNodeWithContentDescription(
            RuntimeEnvironment.getApplication().getString(R.string.article_show_original_web_page)
        ).performClick()

        assertEquals(1, toggles.get())
    }

    @Test
    fun `overflow menu exposes text size action`() {
        val opened = AtomicInteger()
        val context = RuntimeEnvironment.getApplication()
        setContent(onOpenTextSize = { opened.incrementAndGet() })

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.action_more))
            .performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.article_text_size))
            .performClick()

        assertEquals(1, opened.get())
    }

    @Test
    fun `overflow menu marks articles read through the current article`() {
        val marked = AtomicInteger()
        val context = RuntimeEnvironment.getApplication()
        val label = context.getString(R.string.article_mark_feed_read_up_to_here)
        setContent(
            markUnreadAsReadUpToLabel = label,
            onMarkUnreadAsReadUpTo = { marked.incrementAndGet() }
        )

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.action_more))
            .performClick()
        composeTestRule.onNodeWithText(label).performClick()

        assertEquals(1, marked.get())
    }

    @Test
    fun `global overflow menu identifies all feeds in the mark read action`() {
        val context = RuntimeEnvironment.getApplication()
        val label = context.getString(R.string.article_mark_all_feeds_read_up_to_here)
        setContent(markUnreadAsReadUpToLabel = label)

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.action_more))
            .performClick()
        composeTestRule.onNodeWithText(label).assertIsDisplayed()
    }

    @Test
    fun `overflow menu exposes read aloud action`() {
        val starts = AtomicInteger()
        val context = RuntimeEnvironment.getApplication()
        setContent(
            ttsContentState = ArticleTtsContentState.AVAILABLE,
            onInvokeTts = { starts.incrementAndGet() }
        )

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.action_more))
            .performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.article_read_aloud))
            .performClick()

        assertEquals(1, starts.get())
    }

    @Test
    fun `active tts opens the player from the overflow menu`() {
        val invocations = AtomicInteger()
        val context = RuntimeEnvironment.getApplication()
        setContent(
            ttsContentState = ArticleTtsContentState.AVAILABLE,
            isTtsActive = true,
            onInvokeTts = { invocations.incrementAndGet() }
        )

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.action_more))
            .performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.article_open_tts_player))
            .performClick()

        assertEquals(1, invocations.get())
    }

    @Test
    fun `overflow menu keeps read aloud disabled without article text`() {
        val context = RuntimeEnvironment.getApplication()
        setContent(
            ttsContentState = ArticleTtsContentState.UNAVAILABLE
        )

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.action_more))
            .performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.article_read_aloud_unavailable))
            .assertIsNotEnabled()
    }

    @Test
    fun `overflow menu does not expose Chrome shortcut in web mode`() {
        val context = RuntimeEnvironment.getApplication()
        setContent(isWebViewMode = true)

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.action_more))
            .performClick()
        val chromeActions = composeTestRule
            .onAllNodesWithText(context.getString(R.string.article_open_original_in_chrome))
            .fetchSemanticsNodes()
        assertEquals(0, chromeActions.size)
    }

    @Test
    fun `feed mode overflow menu keeps paywall actions without Chrome shortcut`() {
        val selected = AtomicReference<PaywallBypassMethod>()
        val context = RuntimeEnvironment.getApplication()
        val defaultMethod = PaywallBypassMethod.WAYBACK_MACHINE
        setContent(
            defaultPaywallBypassMethod = defaultMethod,
            canUsePaywallBypass = true,
            onBypassPaywall = { selected.set(it) }
        )

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.action_more))
            .performClick()
        val chromeActions = composeTestRule
            .onAllNodesWithText(context.getString(R.string.article_open_original_in_chrome))
            .fetchSemanticsNodes()
        assertEquals(0, chromeActions.size)
        composeTestRule.onNodeWithContentDescription(
            context.getString(
                R.string.article_open_through_paywall_service,
                context.getString(R.string.paywall_wayback_machine)
            )
        ).performClick()

        assertEquals(defaultMethod, selected.get())
    }

    @Test
    fun `overflow menu opens the other sources also over the web page`() {
        val opens = AtomicInteger()
        val context = RuntimeEnvironment.getApplication()
        setContent(isWebViewMode = true, relatedSourceCount = 2, onShowRelatedSources = { opens.incrementAndGet() })

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.action_more)).performClick()
        composeTestRule.onNodeWithText(
            context.resources.getQuantityString(R.plurals.article_show_related_sources, 2, 2)
        ).performClick()

        assertEquals(1, opens.get())
    }

    @Test
    fun demoOmitsSharingAndWebModeEvenWhenOnline() {
        val context = RuntimeEnvironment.getApplication()
        setContent(entryUrl = "https://demo.invalid/1/1", isOnline = true)
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.article_web_unavailable_offline))
            .assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.action_more)).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.action_share)).assertDoesNotExist()
    }

    private fun setContent(
        entryUrl: String = "https://example.com/article",
        isWebViewMode: Boolean = false,
        canUseWebView: Boolean = false,
        onToggleWebView: () -> Unit = {},
        onOpenTextSize: () -> Unit = {},
        ttsContentState: ArticleTtsContentState? = null,
        isTtsActive: Boolean = false,
        onInvokeTts: () -> Unit = {},
        isOnline: Boolean = true,
        defaultPaywallBypassMethod: PaywallBypassMethod? = null,
        canUsePaywallBypass: Boolean = false,
        onBypassPaywall: (PaywallBypassMethod) -> Unit = {},
        markUnreadAsReadUpToLabel: String? = null,
        onMarkUnreadAsReadUpTo: () -> Unit = {},
        relatedSourceCount: Int = 0,
        onShowRelatedSources: () -> Unit = {}
    ) {
        composeTestRule.setContent {
            HReaderTheme {
                ArticleTopBar(
                    entryUrl = entryUrl,
                    feedTitle = "Inbox",
                    listPosition = 2,
                    listSize = 10,
                    isWebViewMode = isWebViewMode,
                    canUseWebView = canUseWebView,
                    isRead = false,
                    onOpenTextSize = onOpenTextSize,
                    onToggleRead = {},
                    onBack = {},
                    onToggleWebView = onToggleWebView,
                    onShare = {},
                    ttsContentState = ttsContentState,
                    isTtsActive = isTtsActive,
                    onInvokeTts = onInvokeTts,
                    isOnline = isOnline,
                    defaultPaywallBypassMethod = defaultPaywallBypassMethod,
                    canUsePaywallBypass = canUsePaywallBypass,
                    onBypassPaywall = onBypassPaywall,
                    markUnreadAsReadUpToLabel = markUnreadAsReadUpToLabel,
                    onMarkUnreadAsReadUpTo = onMarkUnreadAsReadUpTo,
                    relatedSourceCount = relatedSourceCount,
                    onShowRelatedSources = onShowRelatedSources
                )
            }
        }
    }
}

internal class ArticleTopBarTestApplication : Application()
