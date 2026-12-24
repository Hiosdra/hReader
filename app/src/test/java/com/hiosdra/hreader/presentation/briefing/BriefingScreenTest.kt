package com.hiosdra.hreader.presentation.briefing

import com.hiosdra.hreader.presentation.assertControlsAreAccessible
import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.briefing.BriefArticle
import com.hiosdra.hreader.core.application.briefing.ItemKey
import com.hiosdra.hreader.core.application.briefing.Pick
import com.hiosdra.hreader.core.application.briefing.Reason
import com.hiosdra.hreader.core.application.briefing.Response
import com.hiosdra.hreader.core.application.usecase.briefing.BriefingUseCase
import com.hiosdra.hreader.core.application.usecase.briefing.Edition
import com.hiosdra.hreader.core.application.usecase.briefing.Playback
import com.hiosdra.hreader.presentation.theme.HReaderTheme
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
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
@Config(application = BriefingTestApplication::class, sdk = [35], qualifiers = "w400dp-h1100dp")
class BriefingScreenTest {
    @get:Rule val compose = createComposeRule()
    private val useCase = mockk<BriefingUseCase>(relaxed = true)
    private val lead = BriefArticle(1, ItemKey("feed", "url"), "Science", "New discovery", Instant.EPOCH, "Details")
    private val pick = Pick(lead, listOf(lead), Reason.FRESH)
    private val playback = MutableStateFlow(Playback())
    private val context get() = RuntimeEnvironment.getApplication()

    private fun show(
        withModel: Boolean = false,
        promotions: List<BriefArticle> = emptyList(),
        pick: Pick = this.pick
    ) {
        every { useCase.playback } returns playback
        every { useCase.play(any(), any(), any()) } returns null
        coEvery { useCase.edition(null) } returns Edition(listOf(pick), true, withModel, promotions)
        coEvery { useCase.summarize(pick) } returns "Short synthesis"
        val vm = BriefingViewModel(-1L, useCase)
        compose.setContent {
            HReaderTheme {
                BriefingScreen(vm, {}, { _, _, _ -> }, { id, order ->
                    assertEquals(lead.id, id)
                    assertEquals(listOf(lead.id), order)
                })
            }
        }
        compose.assertControlsAreAccessible()
    }

    @Test
    fun excerptIsAvailableWithoutModelAndFeedbackCanBeUndone() {
        show()
        compose.onNodeWithText("Details").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.brief_listen)).performClick()
        verify { useCase.play(any(), listOf(pick), emptyMap()) }
        playback.value = Playback(active = true, story = 0)
        compose.onNodeWithText("1/1 · ${lead.title}").assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.brief_previous_story)).performClick()
        verify { useCase.previousStory() }
        playback.value = Playback()
        compose.onNodeWithContentDescription(context.getString(R.string.action_more)).performClick()
        compose.onNodeWithText(context.getString(R.string.brief_known)).performClick()
        compose.onNodeWithText(context.getString(R.string.action_undo)).performClick()
        verify { useCase.respond(pick, Response.KNOWN) }
        verify { useCase.respond(pick, Response.RESET) }
        compose.onNodeWithText(lead.title).performClick()
        verify { useCase.opened(lead.id) }
    }

    @Test
    fun sourcesOfAStoryCanBeExpandedAndCollapsed() {
        val other = lead.copy(id = 3, key = ItemKey("other", "url"), source = "Other", title = "Same discovery")
        show(pick = Pick(lead, listOf(lead, other), Reason.COVERAGE))
        val sources = context.getString(R.string.brief_sources, 1)
        compose.onNodeWithText(sources).performClick()
        compose.onNodeWithText(other.title).assertIsDisplayed()
        compose.onNodeWithText(sources).performClick()
        compose.onNodeWithText(other.title).assertDoesNotExist()
    }

    @Test
    fun promotionsAndPicksCanBeMarkedReadAndRestored() {
        val deal = lead.copy(id = 7, key = ItemKey("feed", "deal"), title = "Headphones are 30% off")
        coEvery { useCase.markRead(listOf(deal)) } returns setOf(7L)
        coEvery { useCase.markRead(listOf(lead)) } returns setOf(1L)
        show(promotions = listOf(deal))
        compose.onNodeWithText(context.getString(R.string.brief_promotions)).performClick()
        compose.onNodeWithText(deal.title).assertIsDisplayed()
        val mark = context.getString(R.string.brief_mark_read, 1)
        compose.onAllNodesWithText(mark).onFirst().performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.action_undo)).performScrollTo().performClick()
        coVerify { useCase.restoreUnread(setOf(7L)) }
        compose.onAllNodesWithText(mark).onLast().performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.brief_done)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun audioUsesSameGeneratedTextAsScreen() {
        show(withModel = true)
        compose.onNodeWithText(context.getString(R.string.brief_write)).performClick()
        compose.onNodeWithText("Short synthesis").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.brief_listen)).performScrollTo().performClick()
        verify { useCase.play(any(), listOf(pick), mapOf(lead.id to "Short synthesis")) }
    }
}

internal class BriefingTestApplication : Application()
