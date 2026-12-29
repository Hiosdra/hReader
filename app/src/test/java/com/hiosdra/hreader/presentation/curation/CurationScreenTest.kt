package com.hiosdra.hreader.presentation.curation

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.curation.CurationState
import com.hiosdra.hreader.core.application.curation.InMemoryCurationStore
import com.hiosdra.hreader.core.application.curation.MuteRule
import com.hiosdra.hreader.core.application.port.out.FakeSmartFeaturesPreferences
import com.hiosdra.hreader.core.application.usecase.curation.CurationUseCase
import com.hiosdra.hreader.presentation.theme.HReaderTheme
import io.mockk.mockk
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class CurationScreenTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val context = RuntimeEnvironment.getApplication()
    private val store = InMemoryCurationStore().apply {
        update {
            CurationState(rules = listOf(MuteRule("rule", "feed", "Feed", "Deals", listOf("sale"), Instant.EPOCH)))
        }
    }

    private fun show(smartFeaturesEnabled: Boolean) {
        val useCase = CurationUseCase(
            store, mockk(), mockk(), mockk(), FakeSmartFeaturesPreferences(smartFeaturesEnabled)
        )
        val viewModel = CurationViewModel(useCase)
        composeTestRule.setContent {
            HReaderTheme { CurationScreen(viewModel = viewModel, onBack = {}) }
        }
    }

    @Test
    fun `rules can still be removed but not suggested while smart features are off`() {
        show(smartFeaturesEnabled = false)

        composeTestRule.onNodeWithText(context.getString(R.string.curation_proposals_suggest)).assertDoesNotExist()
        composeTestRule.onNodeWithText(context.getString(R.string.curation_intro)).assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.curation_remove_rule)).performClick()

        assertTrue(store.current().rules.isEmpty())
    }

    @Test
    fun `suggestions are offered while smart features are on`() {
        show(smartFeaturesEnabled = true)

        composeTestRule.onNodeWithText(context.getString(R.string.curation_proposals_suggest)).assertIsDisplayed()
    }
}
