package com.hiosdra.hreader.presentation.settings

import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.ai.GemmaModelStatus
import com.hiosdra.hreader.core.application.settings.BackendConfiguration
import com.hiosdra.hreader.core.application.usecase.settings.GemmaSettingsUseCase
import com.hiosdra.hreader.core.application.usecase.settings.LocalNetworkAccessUseCase
import com.hiosdra.hreader.core.application.usecase.settings.SettingsPreferenceUseCase
import com.hiosdra.hreader.core.application.usecase.settings.SettingsUseCase
import com.hiosdra.hreader.core.domain.model.BackendType
import com.hiosdra.hreader.presentation.text.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val settings = mockk<SettingsUseCase>(relaxed = true)
    private val preferences = mockk<SettingsPreferenceUseCase>(relaxed = true)
    private val gemma = mockk<GemmaSettingsUseCase>(relaxed = true)
    private val localNetwork = mockk<LocalNetworkAccessUseCase>()
    private var smartFeaturesEnabled = true

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        every { settings.getBackendConfiguration() } returns
            BackendConfiguration(backendType = BackendType.FRESHRSS, freshRssServerUrl = SERVER_URL)
        every { gemma.status } returns MutableStateFlow(GemmaModelStatus.NotInstalled)
        every { preferences.current() } answers {
            mockk(relaxed = true) { every { smartFeaturesEnabled } returns this@SettingsViewModelTest.smartFeaturesEnabled }
        }
        coEvery { settings.getModels(any()) } returns listOf(mockk(relaxed = true))
        coEvery { settings.verifyConnection(any()) } returns 3
        coEvery { localNetwork.isMissingFor(any()) } returns false
    }

    @Test
    fun demoUsesSavedConfigurationWithoutSubmittingDraftSecrets() {
        var current = BackendConfiguration(BackendType.MINIFLUX, minifluxServerUrl = SERVER_URL)
        every { settings.getBackendConfiguration() } answers { current }
        coEvery { settings.applyBackendConfiguration(any()) } answers {
            current = firstArg()
            true
        }
        val model = viewModel()
        model.onSecretChange("unsaved")
        var finished = false
        model.startDemo { finished = true }
        assertTrue(finished)
        assertEquals(BackendType.DEMO, current.backendType)
        assertEquals("", current.minifluxSecret)
        coVerify(exactly = 0) { settings.verifyConnection(any()) }
        model.signOut()
        assertTrue(model.uiState.value.signOutCompleted)
        assertEquals(BackendType.MINIFLUX, current.backendType)
        assertEquals(SERVER_URL, current.minifluxServerUrl)
    }

    @Test
    fun selectingAnotherServerDuringSetupNeverCommitsDraftCredentials() {
        val model = viewModel()
        model.onUsernameChange("reader")
        model.onSecretChange("unused")
        model.selectSetupBackend(BackendType.MINIFLUX)
        coVerify(exactly = 0) { settings.applyBackendConfiguration(any()) }
        model.startDemo {}
        coVerify(exactly = 1) {
            settings.applyBackendConfiguration(BackendConfiguration(BackendType.FRESHRSS, freshRssServerUrl = SERVER_URL).enterDemo())
        }
        io.mockk.verify(exactly = 0) { settings.syncNow(any(), any()) }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the model list is requested only after the AI settings are opened`() {
        val viewModel = viewModel()
        coVerify(exactly = 0) { settings.getModels(any()) }

        repeat(2) { viewModel.actions.ai.onOpened() }

        coVerify(exactly = 1) { settings.getModels(false) }
    }

    @Test
    fun `the model list is never requested while smart features are off`() {
        smartFeaturesEnabled = false

        viewModel().actions.ai.onOpened()

        coVerify(exactly = 0) { settings.getModels(any()) }
    }

    @Test
    fun `a connection test waits for the answer about local network access`() {
        coEvery { localNetwork.isMissingFor(SERVER_URL) } returns true
        val viewModel = viewModel()

        viewModel.testConnection()

        assertTrue(viewModel.uiState.value.needsLocalNetworkAccess)
        coVerify(exactly = 0) { settings.verifyConnection(any()) }

        coEvery { localNetwork.isMissingFor(SERVER_URL) } returns false
        viewModel.onLocalNetworkAccessAnswered()

        assertFalse(viewModel.uiState.value.needsLocalNetworkAccess)
        assertTrue(viewModel.uiState.value.isConnected)
    }

    @Test
    fun `a refused permission is named as the reason of a failed connection`() {
        coEvery { localNetwork.isMissingFor(SERVER_URL) } returns true
        coEvery { settings.verifyConnection(any()) } throws IOException("timeout")
        val viewModel = viewModel()

        viewModel.testConnection()
        viewModel.onLocalNetworkAccessAnswered()

        assertEquals(
            UiText.Resource(R.string.settings_connect_failed_local_network),
            viewModel.uiState.value.statusMessage
        )
    }

    @Test
    fun `a refused permission does not block a server that answers`() {
        coEvery { localNetwork.isMissingFor(SERVER_URL) } returns true
        val viewModel = viewModel()

        viewModel.testConnection()
        viewModel.onLocalNetworkAccessAnswered()

        assertTrue(viewModel.uiState.value.isConnected)
    }

    private fun viewModel() = SettingsViewModel(
        settings = settings,
        storageUseCase = mockk(relaxed = true),
        preferencesUseCase = preferences,
        gemmaUseCase = gemma,
        networkStatus = mockk(relaxed = true),
        localNetwork = localNetwork
    )

    private companion object {
        const val SERVER_URL = "http://192.168.1.20"
    }
}
