package com.hiosdra.hreader.presentation.article

import com.hiosdra.hreader.presentation.assertControlsAreAccessible
import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.port.out.ArticleTtsState
import com.hiosdra.hreader.core.application.port.out.TtsSynthesis
import com.hiosdra.hreader.core.application.port.out.TtsSynthesisBackend
import com.hiosdra.hreader.core.application.tts.TtsModel
import com.hiosdra.hreader.core.application.tts.TtsModelStatus
import com.hiosdra.hreader.presentation.theme.HReaderTheme
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = ArticleTtsControlsTestApplication::class, sdk = [35])
class ArticleTtsControlsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `mini player opens and exposes playback actions`() {
        val opens = AtomicInteger()
        val pauses = AtomicInteger()
        val stops = AtomicInteger()
        val context = RuntimeEnvironment.getApplication()
        composeTestRule.setContent {
            HReaderTheme {
                ArticleTtsMiniPlayer(
                    state = ArticleTtsState(
                        articleId = 42L,
                        title = "Article title",
                        isPlaying = true,
                        totalChunks = 3,
                        currentChunk = 1,
                        model = TtsModel.SUPERTONIC,
                        synthesis = TtsSynthesis(TtsSynthesisBackend.NPU, 1250)
                    ),
                    onOpen = { opens.incrementAndGet() },
                    onPause = { pauses.incrementAndGet() },
                    onResume = {},
                    onStop = { stops.incrementAndGet() }
                )
            }
        }
        composeTestRule.assertControlsAreAccessible()

        composeTestRule.onNodeWithText("33%", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("NPU", useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithText(synthesisRate(1250), useUnmergedTree = true)
            .assertDoesNotExist()
        composeTestRule.onNodeWithText("Article title", useUnmergedTree = true).performClick()
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.article_pause))
            .performClick()
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.article_stop_reading))
            .performClick()

        assertEquals(1, opens.get())
        assertEquals(1, pauses.get())
        assertEquals(1, stops.get())
    }

    @Test
    fun `mini player keeps its title while leaving and then disappears`() {
        var state by mutableStateOf(ArticleTtsState(articleId = 42L, title = "Article title", isPlaying = true))
        composeTestRule.setContent {
            HReaderTheme {
                ArticleTtsMiniPlayer(state = state, onOpen = {}, onPause = {}, onResume = {}, onStop = {})
            }
        }
        composeTestRule.assertControlsAreAccessible()
        composeTestRule.waitForIdle()

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.runOnUiThread { state = ArticleTtsState() }
        composeTestRule.mainClock.advanceTimeBy(48)
        composeTestRule.onNodeWithText("Article title", useUnmergedTree = true).assertExists()

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Article title", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `mini player skips between paragraphs`() {
        val previous = AtomicInteger()
        val next = AtomicInteger()
        val context = RuntimeEnvironment.getApplication()
        composeTestRule.setContent {
            HReaderTheme {
                ArticleTtsMiniPlayer(
                    state = ArticleTtsState(
                        articleId = 42L,
                        title = "Article title",
                        isPlaying = true,
                        paragraphIndex = 1,
                        paragraphCount = 3
                    ),
                    onOpen = {},
                    onPause = {},
                    onResume = {},
                    onStop = {},
                    onSkipToPreviousParagraph = { previous.incrementAndGet() },
                    onSkipToNextParagraph = { next.incrementAndGet() }
                )
            }
        }
        composeTestRule.assertControlsAreAccessible()

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.tts_previous_paragraph))
            .performClick()
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.tts_next_paragraph))
            .performClick()

        assertEquals(1, previous.get())
        assertEquals(1, next.get())
    }

    @Test
    fun `next paragraph is disabled on the last paragraph`() {
        val context = RuntimeEnvironment.getApplication()
        composeTestRule.setContent {
            HReaderTheme {
                ArticleTtsMiniPlayer(
                    state = ArticleTtsState(
                        articleId = 42L,
                        isPlaying = true,
                        paragraphIndex = 2,
                        paragraphCount = 3
                    ),
                    onOpen = {},
                    onPause = {},
                    onResume = {},
                    onStop = {}
                )
            }
        }
        composeTestRule.assertControlsAreAccessible()

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.tts_next_paragraph))
            .assertIsNotEnabled()
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.tts_previous_paragraph))
            .assertIsEnabled()
    }

    @Test
    fun `player sheet shows controls and selected voice`() {
        val context = RuntimeEnvironment.getApplication()
        composeTestRule.setContent {
            HReaderTheme {
                ArticleTtsPlayerSheet(
                    state = ArticleTtsState(
                        articleId = 42L,
                        title = "Article title",
                        model = TtsModel.ANDROID,
                        isPlaying = true,
                        totalChunks = 3,
                        currentChunk = 1
                    ),
                    temporaryModel = null,
                    configuredModel = TtsModel.ANDROID,
                    modelStatuses = emptyMap(),
                    contentState = ArticleTtsContentState.AVAILABLE,
                    onTemporaryModelChange = {},
                    onPause = {},
                    onResume = {},
                    onStop = {},
                    onRetry = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.assertControlsAreAccessible()

        composeTestRule.onNodeWithText(context.getString(R.string.article_pause))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.article_stop_reading))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(
            context.getString(
                R.string.article_tts_model,
                context.getString(R.string.tts_model_android_name)
            )
        ).assertIsDisplayed()
    }

    @Test
    fun `expanded player follows the audible backend and removes the rate for a system voice`() {
        val context = RuntimeEnvironment.getApplication()
        val cpu = TtsSynthesis(TtsSynthesisBackend.CPU, 620)
        val npu = TtsSynthesis(TtsSynthesisBackend.NPU, 3470)
        var state by mutableStateOf(
            ArticleTtsState(
                articleId = 42L,
                title = "Article title",
                model = TtsModel.KOKORO,
                isPlaying = true,
                synthesis = cpu.copy(isPreparingNpu = true)
            )
        )
        showPlayerSheet { state }
        val preparing = context.getString(R.string.tts_cpu_preparing_npu)
        val cpuRate = synthesisRate(620)
        val npuRate = synthesisRate(3470)
        composeTestRule.assertControlsAreAccessible()
        composeTestRule.onNodeWithText(preparing).assertIsDisplayed()
        composeTestRule.onNodeWithText(cpuRate).assertIsDisplayed()
        composeTestRule.onNodeWithText("NPU").assertDoesNotExist()

        composeTestRule.runOnIdle { state = state.copy(synthesis = cpu) }
        composeTestRule.onNodeWithText("CPU").assertIsDisplayed()
        composeTestRule.onNodeWithText(preparing).assertDoesNotExist()

        composeTestRule.runOnIdle { state = state.copy(synthesis = npu) }
        composeTestRule.onNodeWithText("NPU").assertIsDisplayed()
        composeTestRule.onNodeWithText(npuRate).assertIsDisplayed()
        composeTestRule.onNodeWithText(cpuRate).assertDoesNotExist()

        composeTestRule.runOnIdle { state = state.copy(model = TtsModel.ANDROID, synthesis = null) }
        composeTestRule.onNodeWithText("NPU").assertDoesNotExist()
        composeTestRule.onNodeWithText("CPU").assertDoesNotExist()
        composeTestRule.onNodeWithText(npuRate).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "pl-w320dp-h640dp-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `large Polish text leaves synthesis and playback controls readable`() {
        RuntimeEnvironment.setFontScale(1.7f)
        val context = RuntimeEnvironment.getApplication()
        showPlayerSheet(fontScale = 1.7f) {
            ArticleTtsState(
                articleId = 42L,
                title = "Jak działa akceleracja mowy w telefonie?",
                model = TtsModel.KOKORO,
                isPlaying = true,
                totalChunks = 18,
                synthesis = TtsSynthesis(TtsSynthesisBackend.CPU, 1684, isPreparingNpu = true)
            )
        }
        composeTestRule.assertControlsAreAccessible()
        listOf(
            context.getString(R.string.tts_previous_paragraph),
            context.getString(R.string.tts_next_paragraph),
            context.getString(R.string.tts_cpu_preparing_npu),
            synthesisRate(1684)
        ).forEach { text ->
            val layouts = mutableListOf<TextLayoutResult>()
            composeTestRule.onNodeWithText(text, useUnmergedTree = true)
                .performScrollTo()
                .assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
            val layout = layouts.single()
            assertTrue(text, layout.layoutInput.density.fontScale >= 1.7f)
            assertFalse(text, layout.didOverflowHeight)
            assertFalse(text, layout.isLineEllipsized(layout.lineCount - 1))
            assertEquals(text, text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        }
    }

    private fun synthesisRate(rate: Int): String =
        RuntimeEnvironment.getApplication().resources.getQuantityString(R.plurals.tts_synthesis_rate, rate, rate)

    private fun showPlayerSheet(fontScale: Float = 1f, state: () -> ArticleTtsState) {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                HReaderTheme {
                    ArticleTtsPlayerSheet(
                        state = state(),
                        temporaryModel = null,
                        configuredModel = TtsModel.KOKORO,
                        modelStatuses = emptyMap(),
                        contentState = ArticleTtsContentState.AVAILABLE,
                        onTemporaryModelChange = {},
                        onPause = {},
                        onResume = {},
                        onStop = {},
                        onRetry = {},
                        onDismiss = {}
                    )
                }
            }
        }
    }

    @Test
    fun `player sheet lets user select a temporary voice`() {
        val selected = AtomicReference<TtsModel?>()
        val context = RuntimeEnvironment.getApplication()
        composeTestRule.setContent {
            HReaderTheme {
                ArticleTtsPlayerSheet(
                    state = ArticleTtsState(articleId = 42L, isPlaying = true),
                    temporaryModel = null,
                    configuredModel = TtsModel.ANDROID,
                    modelStatuses = mapOf(TtsModel.ANDROID to TtsModelStatus.Available),
                    contentState = ArticleTtsContentState.AVAILABLE,
                    onTemporaryModelChange = { selected.set(it) },
                    onPause = {},
                    onResume = {},
                    onStop = {},
                    onRetry = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.assertControlsAreAccessible()

        composeTestRule.onNodeWithText(
            context.getString(
                R.string.article_tts_model,
                context.getString(R.string.tts_model_android_name)
            )
        ).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.tts_model_android_name))
            .performClick()

        assertEquals(TtsModel.ANDROID, selected.get())
    }

    @Test
    fun `player sheet exposes retry after playback error`() {
        val retries = AtomicInteger()
        val context = RuntimeEnvironment.getApplication()
        composeTestRule.setContent {
            HReaderTheme {
                ArticleTtsPlayerSheet(
                    state = ArticleTtsState(
                        articleId = 42L,
                        error = "Playback failed"
                    ),
                    temporaryModel = null,
                    configuredModel = TtsModel.ANDROID,
                    modelStatuses = emptyMap(),
                    contentState = ArticleTtsContentState.AVAILABLE,
                    onTemporaryModelChange = {},
                    onPause = {},
                    onResume = {},
                    onStop = {},
                    onRetry = { retries.incrementAndGet() },
                    onDismiss = {}
                )
            }
        }
        composeTestRule.assertControlsAreAccessible()

        composeTestRule.onNodeWithText(context.getString(R.string.action_retry)).performClick()

        assertEquals(1, retries.get())
    }
}

internal class ArticleTtsControlsTestApplication : Application()
