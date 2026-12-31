package com.hiosdra.hreader.presentation.story

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.lifecycle.SavedStateHandle
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.story.StoryArticle
import com.hiosdra.hreader.core.application.usecase.story.RelatedSourcesUseCase
import com.hiosdra.hreader.presentation.assertControlsAreAccessible
import com.hiosdra.hreader.presentation.theme.HReaderTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = RelatedSourcesSheetTestApplication::class, sdk = [35])
class RelatedSourcesSheetTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()
    private val stored = MutableStateFlow(
        listOf(article(2L, "Second source", isRead = false), article(3L, "Third source", isRead = true))
    )
    private val useCase = mockk<RelatedSourcesUseCase> {
        every { observeOtherSources(1L) } returns stored
    }
    private val viewModel = RelatedSourcesViewModel(useCase, SavedStateHandle())
    private val opened = mutableListOf<Long>()

    @Test
    fun `sources are named with their read state and stay usable with the largest font`() {
        setContent(fontScale = 2f)
        composeTestRule.runOnIdle { viewModel.show(1L) }

        composeTestRule.onNodeWithText(context.getString(R.string.related_sources_title)).assertIsDisplayed()
        composeTestRule.onNodeWithText("Second source").assert(hasState(R.string.article_unread))
        composeTestRule.onNodeWithText("Third source").assert(hasState(R.string.article_read))
        composeTestRule.assertControlsAreAccessible()
    }

    @Test
    fun `choosing a read source closes the sheet and opens the article`() {
        setContent()
        composeTestRule.runOnIdle { viewModel.show(1L) }

        composeTestRule.onNodeWithText("Third source").performClick()

        composeTestRule.onNodeWithText("Third source").assertDoesNotExist()
        assertEquals(listOf(3L), opened)
    }

    @Test
    fun `the sheet closes for good when the story is gone`() {
        setContent()
        composeTestRule.runOnIdle { viewModel.show(1L) }
        composeTestRule.onNodeWithText("Second source").assertIsDisplayed()
        val sources = stored.value

        stored.value = emptyList()
        composeTestRule.onNodeWithText("Second source").assertDoesNotExist()
        stored.value = sources

        composeTestRule.onNodeWithText("Second source").assertDoesNotExist()
    }

    private fun hasState(resource: Int) =
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, context.getString(resource))

    private fun setContent(fontScale: Float = 1f) {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                HReaderTheme { RelatedSourcesSheet(viewModel, onOpen = opened::add) }
            }
        }
    }

    private fun article(id: Long, title: String, isRead: Boolean) =
        StoryArticle(id, title, id, "Feed $id", Instant.EPOCH, isRead)
}

internal class RelatedSourcesSheetTestApplication : Application()
