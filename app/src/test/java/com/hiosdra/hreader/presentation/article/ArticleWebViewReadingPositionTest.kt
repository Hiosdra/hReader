package com.hiosdra.hreader.presentation.article

import android.app.Application
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = ArticleWebViewReadingPositionTestApplication::class, sdk = [35])
class ArticleWebViewReadingPositionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `restores persisted progress before writing after screen recreation`() {
        val restorationTester = StateRestorationTester(composeTestRule)
        val persistedProgress = AtomicReference(0.5f)
        val writes = mutableListOf<Float>()
        val visibleProgress = AtomicReference(0f)

        restorationTester.setContent {
            var scrollProgress by remember { mutableStateOf(0f) }
            visibleProgress.set(scrollProgress)
            ArticleReadingPositionTracker(
                entryId = 1L,
                contentKey = 1,
                effectKey = 1,
                readingPositionLoaded = true,
                savedReadingProgress = persistedProgress.get(),
                positionReady = true,
                currentProgress = { scrollProgress to true },
                restorePosition = { scrollProgress = it },
                onReadingProgressChanged = { _, progress ->
                    writes.add(progress)
                    persistedProgress.set(progress)
                },
                onReadingCompleted = {}
            )
        }

        composeTestRule.waitForIdle()
        assertEquals(0.5f, visibleProgress.get(), 0.001f)
        restorationTester.emulateSavedInstanceStateRestore()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(READING_POSITION_SAMPLE_MILLIS + 1)
        composeTestRule.waitForIdle()

        assertEquals(0.5f, visibleProgress.get(), 0.001f)
        assertEquals(0.5f, persistedProgress.get(), 0.001f)
        assertTrue(writes.isNotEmpty())
        assertTrue(writes.all { it == 0.5f })
    }

    @Test
    fun `does not write progress while restoration is suspended`() {
        val restorationAllowed = CompletableDeferred<Unit>()
        val writes = mutableListOf<Float>()
        var scrollProgress by mutableStateOf(0f)
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.setContent {
            ArticleReadingPositionTracker(
                entryId = 1L,
                contentKey = 1,
                effectKey = 1,
                readingPositionLoaded = true,
                savedReadingProgress = 0.5f,
                positionReady = true,
                currentProgress = { scrollProgress to true },
                restorePosition = {
                    restorationAllowed.await()
                    scrollProgress = it
                },
                onReadingProgressChanged = { _, progress -> writes.add(progress) },
                onReadingCompleted = {}
            )
        }

        composeTestRule.mainClock.advanceTimeBy(READING_POSITION_SAMPLE_MILLIS * 2)
        composeTestRule.waitForIdle()
        assertTrue(writes.isEmpty())

        composeTestRule.runOnIdle { restorationAllowed.complete(Unit) }
        composeTestRule.mainClock.advanceTimeBy(READING_POSITION_SAMPLE_MILLIS * 2)
        composeTestRule.waitForIdle()
        assertTrue(writes.isNotEmpty())
        assertTrue(writes.all { it == 0.5f })
    }

    @Test
    fun `does not flush an unrestored position when leaving the screen`() {
        val restorationAllowed = CompletableDeferred<Unit>()
        val writes = mutableListOf<Float>()
        var showReader by mutableStateOf(true)

        composeTestRule.setContent {
            if (showReader) {
                ArticleReadingPositionTracker(
                    entryId = 1L,
                    contentKey = 1,
                    effectKey = 1,
                    readingPositionLoaded = true,
                    savedReadingProgress = 0.5f,
                    positionReady = true,
                    currentProgress = { 0f to true },
                    restorePosition = { restorationAllowed.await() },
                    onReadingProgressChanged = { _, progress -> writes.add(progress) },
                    onReadingCompleted = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { showReader = false }
        composeTestRule.waitForIdle()
        assertTrue(writes.isEmpty())
    }

    @Test
    fun `keeps the restored progress when the page grows afterwards`() {
        val scrollState = ScrollState(0)
        val restoredScroll = RestoredArticleScroll(ComposeArticleScrollTarget(scrollState))
        val writes = mutableListOf<Float>()
        var contentHeightPx by mutableIntStateOf(50_400)

        composeTestRule.setContent {
            val density = LocalDensity.current
            LaunchedEffect(Unit) { restoredScroll.followContentHeight() }
            ArticleReadingPositionTracker(
                entryId = 1L,
                contentKey = 1,
                effectKey = contentHeightPx,
                readingPositionLoaded = true,
                savedReadingProgress = 0.5f,
                positionReady = true,
                currentProgress = { restoredScroll.progress to (scrollState.maxValue > 0) },
                restorePosition = restoredScroll::restore,
                onReadingProgressChanged = { _, progress -> writes.add(progress) },
                onReadingCompleted = {}
            )
            Column(Modifier.height(with(density) { 400.toDp() }).verticalScroll(scrollState)) {
                Spacer(Modifier.height(with(density) { contentHeightPx.toDp() }))
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(25_000, scrollState.value)

        composeTestRule.runOnIdle { contentHeightPx = 100_400 }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(READING_POSITION_SAMPLE_MILLIS * 2)
        composeTestRule.waitForIdle()

        assertEquals(0.5f, articleScrollProgress(scrollState.value, scrollState.maxValue), 0.001f)
        assertTrue(writes.isNotEmpty())
        assertTrue(writes.all { abs(it - 0.5f) < 0.001f })

        composeTestRule.runOnIdle { scrollState.dispatchRawDelta(10_000f) }
        composeTestRule.mainClock.advanceTimeBy(READING_POSITION_SAMPLE_MILLIS * 2)
        composeTestRule.waitForIdle()
        assertEquals(0.6f, writes.last(), 0.001f)

        composeTestRule.runOnIdle { contentHeightPx = 120_400 }
        composeTestRule.waitForIdle()
        assertEquals(60_000, scrollState.value)
    }

    @Test
    fun `an internally scrolled page keeps its restored progress while it grows`() {
        var offset by mutableIntStateOf(0)
        var maxOffset by mutableIntStateOf(1_000)
        val scroll = RestoredArticleScroll(WebViewArticleScrollTarget({ offset }, { maxOffset }) { offset = it })
        composeTestRule.setContent {
            LaunchedEffect(Unit) {
                scroll.restore(0.5f)
                scroll.followContentHeight()
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(500, offset)

        composeTestRule.runOnIdle { maxOffset = 3_000 }
        composeTestRule.waitForIdle()
        assertEquals(1_500, offset)
        assertEquals(0.5f, scroll.progress, 0.001f)

        composeTestRule.runOnIdle { offset = 2_000 }
        composeTestRule.runOnIdle { maxOffset = 4_000 }
        composeTestRule.waitForIdle()
        assertEquals(2_000, offset)
    }

    @Test
    fun `returning to the restored place does not resume following it`() {
        var offset by mutableIntStateOf(0)
        var maxOffset by mutableIntStateOf(1_000)
        val scroll = RestoredArticleScroll(WebViewArticleScrollTarget({ offset }, { maxOffset }) { offset = it })
        composeTestRule.setContent {
            LaunchedEffect(Unit) {
                scroll.restore(0.5f)
                scroll.followContentHeight()
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { offset = 700 }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { offset = 500 }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { maxOffset = 3_000 }
        composeTestRule.waitForIdle()
        assertEquals(500, offset)
    }

    @Test
    fun `a late report of the offset before restoring does not stop following`() {
        var offset by mutableIntStateOf(0)
        var maxOffset by mutableIntStateOf(1_000)
        val scroll = RestoredArticleScroll(WebViewArticleScrollTarget({ offset }, { maxOffset }) { offset = it })
        composeTestRule.setContent {
            LaunchedEffect(Unit) {
                scroll.restore(0.5f)
                scroll.followContentHeight()
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { offset = 0 }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { offset = 500 }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { maxOffset = 3_000 }
        composeTestRule.waitForIdle()
        assertEquals(1_500, offset)
    }

    @Test
    fun `persists scroll changes after the effect starts`() {
        val persistedProgress = AtomicReference<Float>()
        var scrollY by mutableIntStateOf(0)

        composeTestRule.setContent {
            ArticleReadingPositionTracker(
                entryId = 1L,
                contentKey = 1,
                effectKey = listOf(1, 2_000, 1_000),
                readingPositionLoaded = true,
                savedReadingProgress = null,
                positionReady = true,
                currentProgress = {
                    articleScrollProgress(
                        scrollY,
                        readerWebViewMaxScrollPx(contentHeightPx = 2_000, viewportHeightPx = 1_000)
                    ) to true
                },
                restorePosition = {},
                onReadingProgressChanged = { _, progress -> persistedProgress.set(progress) },
                onReadingCompleted = {}
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { scrollY = 500 }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(READING_POSITION_SAMPLE_MILLIS + 1)
        composeTestRule.waitForIdle()

        assertEquals(0.5f, persistedProgress.get(), 0.001f)
    }
}

internal class ArticleWebViewReadingPositionTestApplication : Application()
