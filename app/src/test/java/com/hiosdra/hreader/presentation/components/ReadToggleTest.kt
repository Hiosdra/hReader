package com.hiosdra.hreader.presentation.components

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.presentation.theme.HReaderTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ReadToggleTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `toggle reports its state and keeps a full touch target`() {
        var isRead by mutableStateOf(false)
        composeTestRule.setContent {
            HReaderTheme {
                ReadToggle(isRead = isRead, actionLabel = "Mark", animated = true, onChange = { isRead = it })
            }
        }
        val toggle = composeTestRule.onNodeWithContentDescription("Mark")

        toggle.assertIsOff().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        toggle.assertIsOn().performClick()
        toggle.assertIsOff()
    }
}
