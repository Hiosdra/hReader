package com.hiosdra.hreader.presentation.settings

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.assertControlsAreAccessible
import com.hiosdra.hreader.presentation.theme.HReaderTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = BackendServerFieldsTestApplication::class, sdk = [32])
class BackendServerFieldsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val httpsHint = RuntimeEnvironment.getApplication().getString(R.string.server_url_requires_https)

    @Test
    fun `plain HTTP address explains that HTTPS is required`() {
        setContent("http://192.168.1.5:8080")

        composeTestRule.onNodeWithText(httpsHint, useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.assertControlsAreAccessible()
    }

    @Test
    fun `secure address shows no hint`() {
        setContent("https://rss.example.com")

        composeTestRule.onNodeWithText(httpsHint, useUnmergedTree = true).assertDoesNotExist()
    }

    private fun setContent(serverUrl: String) {
        composeTestRule.setContent {
            HReaderTheme {
                BackendServerFields(
                    state = ServerSettingsUiState(serverUrl = serverUrl),
                    onBackendTypeChange = {},
                    onServerUrlChange = {},
                    onUsernameChange = {},
                    onSecretChange = {},
                    onTestConnection = {},
                    isCleartextPermitted = { false }
                )
            }
        }
    }
}

internal class BackendServerFieldsTestApplication : Application()
