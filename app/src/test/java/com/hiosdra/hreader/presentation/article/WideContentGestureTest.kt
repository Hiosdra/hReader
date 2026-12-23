package com.hiosdra.hreader.presentation.article

import android.app.Application
import android.content.Context
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val READER = "reader"

private class TouchForwarder(context: Context, private val reader: ReaderWebView) : FrameLayout(context) {
    init {
        addView(reader)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        reader.dispatchTouchEvent(event)
        return true
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class WideContentGestureTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val pager = PagerState { 3 }
    private val scroll = ScrollState(0)

    private fun showReader(wideContent: List<ClosedFloatingPointRange<Float>>) {
        composeTestRule.setContent {
            HorizontalPager(pager, Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    AndroidView(
                        factory = { context -> 
                            ReaderWebView(context).apply {
                                wideContentRanges = wideContent
                            }.let { reader -> TouchForwarder(context, reader) }
                        },
                        modifier = Modifier.fillMaxWidth().height(400.dp).testTag(READER)
                    )
                    Spacer(Modifier.height(2000.dp))
                }
            }
        }
    }

    @Test
    fun swipingSidewaysOverATableScrollsTheTableInsteadOfThePager() {
        showReader(listOf(0f..400f))
        composeTestRule.onNodeWithTag(READER).performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()
        assertEquals(0, pager.currentPage)
    }

    @Test
    fun swipingUpOverATableStillScrollsTheArticle() {
        showReader(listOf(0f..400f))
        composeTestRule.onNodeWithTag(READER).performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()
        assertTrue(scroll.value > 0)
    }

    @Test
    fun swipingSidewaysOverTextTurnsThePage() {
        showReader(emptyList())
        composeTestRule.onNodeWithTag(READER).performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()
        assertEquals(1, pager.currentPage)
    }

    @Test
    fun rangesComeBackFromThePage() {
        assertEquals(listOf(10.5f..90f, 200f..240f), parseWideContentRanges("\"10.5,90;200,240\""))
        assertEquals(emptyList<ClosedFloatingPointRange<Float>>(), parseWideContentRanges("\"\""))
    }
}
