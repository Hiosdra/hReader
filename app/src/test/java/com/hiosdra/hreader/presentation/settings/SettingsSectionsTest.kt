package com.hiosdra.hreader.presentation.settings

import com.hiosdra.hreader.presentation.assertControlsAreAccessible
import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.ai.AiModel
import com.hiosdra.hreader.core.application.ai.GemmaBackend
import com.hiosdra.hreader.core.application.ai.GemmaModelDownloadPreflight
import com.hiosdra.hreader.core.application.ai.GemmaModelStatus
import com.hiosdra.hreader.core.application.usecase.settings.GemmaSettingsSnapshot
import com.hiosdra.hreader.core.application.sync.SyncMode
import com.hiosdra.hreader.core.application.sync.SyncOperationState
import com.hiosdra.hreader.core.application.sync.SyncOperationStatus
import com.hiosdra.hreader.core.application.storage.StorageCategory
import com.hiosdra.hreader.core.application.storage.StorageCategoryUsage
import com.hiosdra.hreader.core.application.storage.StorageCleanupAction
import com.hiosdra.hreader.core.application.storage.StorageSnapshot
import com.hiosdra.hreader.core.domain.model.OfflineReadiness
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
@Config(application = SettingsSectionsTestApplication::class, sdk = [35])
class SettingsSectionsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `settings group is collapsed by default and expands on click`() {
        val title = "Storage"
        val content = "Storage details"

        composeTestRule.setContent {
            HReaderTheme {
                SettingsGroup(
                    title = title,
                    summary = "Manage local storage"
                ) {
                    Text(content)
                }
            }
        }
        composeTestRule.assertControlsAreAccessible()

        composeTestRule.onNodeWithText(content).assertDoesNotExist()
        composeTestRule.onNode(hasText(title) and hasClickAction()).performClick()
        composeTestRule.onNodeWithText(content).assertIsDisplayed()
    }

    @Test
    fun demoExitExposesCleanupErrorsAndRemainsAccessible() {
        val context = RuntimeEnvironment.getApplication()
        val state = ServerSettingsUiState(
            statusMessage = com.hiosdra.hreader.presentation.text.UiText.Resource(R.string.settings_clear_articles_failed)
        )
        composeTestRule.setContent { HReaderTheme { DemoServerSection(state) {} } }
        composeTestRule.assertControlsAreAccessible()
        composeTestRule.onNodeWithText(context.getString(R.string.settings_clear_articles_failed)).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.leave_demo)).assertIsDisplayed()
    }

    @Test
    fun demoKeepsServerExitAndOmitsNetworkDownloadSettings() {
        val context = RuntimeEnvironment.getApplication()
        composeTestRule.setContent {
            HReaderTheme {
                SettingsHome(
                    summaries = emptyMap(),
                    onOpen = {},
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(),
                    isDemo = true
                )
            }
        }
        composeTestRule.assertControlsAreAccessible()
        composeTestRule.onNodeWithText(context.getString(R.string.settings_rss_server)).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.settings_sync)).assertDoesNotExist()
        composeTestRule.onNodeWithText(context.getString(R.string.travel_mode_title)).assertDoesNotExist()
    }

    @Test
    fun `settings home lists every page with its one-line status and opens it`() {
        val opened = AtomicReference<SettingsPage?>(null)
        val context = RuntimeEnvironment.getApplication()

        composeTestRule.setContent {
            HReaderTheme {
                SettingsHome(
                    summaries = mapOf(SettingsPage.SYNC to "Every hour"),
                    onOpen = { opened.set(it) },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues()
                )
            }
        }
        composeTestRule.assertControlsAreAccessible()

        composeTestRule.onNodeWithText(context.getString(R.string.settings_category_account)).assertIsDisplayed()
        composeTestRule.onNodeWithText("Every hour").assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.settings_sync)).performClick()
        assertEquals(SettingsPage.SYNC, opened.get())
    }

    @Test
    fun `a device without a local model runtime cannot start the download`() {
        val context = RuntimeEnvironment.getApplication()
        var isSupported by mutableStateOf(false)

        composeTestRule.setContent {
            HReaderTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GemmaSettingsSection(
                        state = GemmaSettingsSnapshot(
                            status = GemmaModelStatus.NotInstalled,
                            modelSizeBytes = 1L,
                            isSupported = isSupported,
                            preflight = GemmaModelDownloadPreflight(
                                availableBytes = 2L,
                                requiredBytes = 1L,
                                isLowRamDevice = false
                            )
                        ),
                        backend = GemmaBackend.AUTO,
                        onBackendChange = {},
                        unmeteredOnly = true,
                        onUnmeteredOnlyChange = {},
                        actions = GemmaRuntimeSettingsActions({}, {}, {}, {}),
                        onRequestNotifications = {}
                    )
                }
            }
        }

        val download = composeTestRule.onNodeWithText(context.getString(R.string.ai_download_model))
        val explanation = composeTestRule.onNodeWithText(context.getString(R.string.ai_model_unsupported_device))
        download.assertIsNotEnabled()
        explanation.assertExists()

        isSupported = true
        composeTestRule.waitForIdle()
        download.assertIsEnabled()
        explanation.assertDoesNotExist()
    }

    @Test
    fun `settings home hides AI pages while smart features are off`() {
        val context = RuntimeEnvironment.getApplication()

        composeTestRule.setContent {
            HReaderTheme {
                SettingsHome(
                    summaries = emptyMap(),
                    onOpen = {},
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(),
                    smartFeaturesEnabled = false
                )
            }
        }

        composeTestRule.onNodeWithText(context.getString(R.string.settings_reading_experience)).assertExists()
        composeTestRule.onNodeWithText(context.getString(R.string.settings_local_ai)).assertDoesNotExist()
        composeTestRule.onNodeWithText(context.getString(R.string.settings_ai_features)).assertDoesNotExist()
    }

    @Test
    fun `privacy section turns smart features off next to crash reports`() {
        val context = RuntimeEnvironment.getApplication()
        val smartFeatures = AtomicReference<Boolean>()

        composeTestRule.setContent {
            HReaderTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    DiagnosticsSettingsSection(
                        errorReportingEnabled = false,
                        onErrorReportingChange = {},
                        smartFeaturesEnabled = true,
                        onSmartFeaturesChange = smartFeatures::set,
                        onShowPerformance = {}
                    )
                }
            }
        }
        composeTestRule.assertControlsAreAccessible()

        composeTestRule.onNodeWithText(context.getString(R.string.smart_features_off_title))
            .performScrollTo().performClick()

        assertEquals(false, smartFeatures.get())
    }

    @Test
    fun `sync section forwards interval and toggle changes`() {
        val context = RuntimeEnvironment.getApplication()
        val selectedInterval = AtomicInteger()
        val selectedMode = AtomicReference<SyncMode>()
        val unmeteredOnly = AtomicReference<Boolean>()
        val freshnessCalls = AtomicInteger()

        composeTestRule.setContent {
            HReaderTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SyncSection(
                        state = SyncUiState(intervalMinutes = 15),
                        onIntervalChange = selectedInterval::set,
                        onSyncModeChange = selectedMode::set,
                        onUnmeteredOnlyChange = unmeteredOnly::set,
                        onSyncWhileRoamingChange = {},
                        onQuietHoursEnabledChange = {},
                        onQuietHoursChange = { _, _ -> },
                        onOpenFreshness = { freshnessCalls.incrementAndGet() }
                    )
                }
            }
        }
        composeTestRule.assertControlsAreAccessible()

        composeTestRule.onNodeWithText(context.getString(R.string.sync_automatic)).performClick()
        composeTestRule.onNodeWithText(
            context.resources.getQuantityString(R.plurals.sync_hours, 1, 1)
        ).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.sync_mode)).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.sync_mode_fast)).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.sync_wifi_only)).performClick()
        composeTestRule.onNode(
            hasText(context.getString(R.string.sync_health)) and hasClickAction()
        ).performScrollTo().performClick()

        assertEquals(60, selectedInterval.get())
        assertEquals(SyncMode.FAST, selectedMode.get())
        assertEquals(true, unmeteredOnly.get())
        assertEquals(1, freshnessCalls.get())
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `sync settings align and show full text at double font size`() {
        val context = RuntimeEnvironment.getApplication()
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                HReaderTheme {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                        SettingsCard {
                            SyncSection(
                                state = SyncUiState(syncMode = SyncMode.FAST, quietHoursEnabled = true),
                                onIntervalChange = {},
                                onUnmeteredOnlyChange = {},
                                onSyncWhileRoamingChange = {},
                                onQuietHoursEnabledChange = {},
                                onQuietHoursChange = { _, _ -> }
                            )
                        }
                    }
                }
            }
        }
        composeTestRule.assertControlsAreAccessible()

        fun textNode(id: Int) = composeTestRule.onNodeWithText(context.getString(id), useUnmergedTree = true)

        val start = textNode(R.string.sync_automatic).getUnclippedBoundsInRoot().left
        listOf(
            R.string.sync_frequency_description,
            R.string.sync_mode_fast,
            R.string.sync_mode_fast_description,
            R.string.sync_wifi_only,
            R.string.sync_wifi_description,
            R.string.sync_roaming,
            R.string.sync_roaming_description,
            R.string.sync_quiet_hours,
            R.string.sync_quiet_from,
            R.string.sync_health_description
        ).forEach { id ->
            val node = textNode(id).performScrollTo().assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
            val layout = layouts.single()
            val text = context.getString(id)
            assertFalse(text, layout.didOverflowHeight)
            assertEquals(text, text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
            assertEquals(text, start, node.getUnclippedBoundsInRoot().left)
        }
    }

    @Test
    fun `offline section forwards preparation and cache choices`() {
        val prepareCalls = mutableListOf<Boolean>()
        val imageSetting = AtomicReference<Boolean>()
        val imagesOnWifi = AtomicReference<Boolean>()
        val cacheBudget = AtomicInteger()

        composeTestRule.setContent {
            HReaderTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OfflineReadinessSection(
                        state = OfflineUiState(
                            readiness = OfflineReadiness(offlineTargetCount = 2, storedContentCount = 1),
                            imageDownloadEnabled = true
                        ),
                        onPrepare = { prepareCalls += it },
                        onBacklogTargetChange = {},
                        onImageDownloadEnabledChange = imageSetting::set,
                        onImagesUnmeteredOnlyChange = imagesOnWifi::set,
                        onImageCacheBudgetChange = cacheBudget::set
                    )
                }
            }
        }
        composeTestRule.assertControlsAreAccessible()

        val context = RuntimeEnvironment.getApplication()
        composeTestRule.onNodeWithText(context.getString(R.string.offline_download_reading)).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.offline_download_pages)).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.offline_download_reading)).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.offline_download_images)).performScrollTo().performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.offline_images_wifi_only)).performScrollTo().performClick()
        composeTestRule.onNode(
            hasText(context.getString(R.string.offline_image_budget, 500)) and hasClickAction()
        ).performScrollTo().performClick()

        assertEquals(listOf(false, true), prepareCalls)
        assertEquals(false, imageSetting.get())
        assertEquals(false, imagesOnWifi.get())
        assertEquals(500, cacheBudget.get())
    }

    @Test
    fun `offline section offers retry when preparation leaves content missing`() {
        val retryCalls = AtomicInteger()
        val context = RuntimeEnvironment.getApplication()

        composeTestRule.setContent {
            HReaderTheme {
                OfflineReadinessSection(
                    state = OfflineUiState(
                        readiness = OfflineReadiness(
                            offlineTargetCount = 2,
                            storedContentCount = 1
                        ),
                        preparationStatus = SyncOperationStatus(SyncOperationState.SUCCEEDED)
                    ),
                    onPrepare = {},
                    onBacklogTargetChange = {},
                    onImageDownloadEnabledChange = {},
                    onImagesUnmeteredOnlyChange = {},
                    onImageCacheBudgetChange = {},
                    onRetry = { retryCalls.incrementAndGet() }
                )
            }
        }
        composeTestRule.assertControlsAreAccessible()

        composeTestRule.onNodeWithText(
            context.resources.getQuantityString(R.plurals.offline_download_partial, 1, 1)
        ).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.action_retry)).performClick()

        assertEquals(1, retryCalls.get())
    }

    @Test
    fun `a full image limit is explained instead of offering a pointless retry`() {
        val context = RuntimeEnvironment.getApplication()

        composeTestRule.setContent {
            HReaderTheme {
                OfflineReadinessSection(
                    state = OfflineUiState(
                        readiness = OfflineReadiness(
                            offlineTargetCount = 2,
                            storedContentCount = 2,
                            storedImageBytes = 200L * 1024 * 1024,
                            expectedImageCount = 5,
                            storedExpectedImageCount = 3,
                            unavailableImageCount = 1
                        ),
                        imageCacheBudgetMegabytes = 200,
                        preparationStatus = SyncOperationStatus(SyncOperationState.SUCCEEDED)
                    ),
                    onPrepare = {},
                    onBacklogTargetChange = {},
                    onImageDownloadEnabledChange = {},
                    onImagesUnmeteredOnlyChange = {},
                    onImageCacheBudgetChange = {},
                    onRetry = {}
                )
            }
        }

        composeTestRule.onNodeWithText(context.getString(R.string.offline_image_limit_reached)).assertExists()
        composeTestRule.onNodeWithText(
            context.getString(R.string.offline_images_unavailable, 1),
            substring = true
        ).assertExists()
        composeTestRule.onNodeWithText(
            context.resources.getQuantityString(R.plurals.offline_download_complete_missing_images, 3, 3)
        ).assertExists()
        composeTestRule.onNodeWithText(context.getString(R.string.action_retry)).assertDoesNotExist()
    }

    @Test
    fun `AI credibility toggle reveals explanation and model row opens picker`() {
        val pickerCalls = AtomicInteger()

        composeTestRule.setContent {
            var credibilityEnabled by remember { mutableStateOf(false) }
            HReaderTheme {
                AiSettingsSection(
                    credibilityScoreEnabled = credibilityEnabled,
                    onCredibilityScoreChange = { credibilityEnabled = it },
                    openRouterApiKey = "",
                    onOpenRouterApiKeyChange = {},
                    aiModels = AiModelsUiState(selectedModelId = AiModel.DEFAULT_ID),
                    onOpenModelPicker = { pickerCalls.incrementAndGet() }
                )
            }
        }
        composeTestRule.assertControlsAreAccessible()

        val context = RuntimeEnvironment.getApplication()
        composeTestRule.onNodeWithText(
            context.getString(R.string.settings_show_credibility_chip)
        ).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.settings_rating_meaning))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.settings_model)).performClick()

        assertEquals(1, pickerCalls.get())
    }

    @Test
    fun `local data section requires confirmation before resync`() {
        val resyncCalls = AtomicInteger()

        composeTestRule.setContent {
            HReaderTheme {
                LocalDataSection(
                    state = SyncUiState(),
                    canSignOut = true,
                    isBusy = false,
                    onResyncFromScratch = { resyncCalls.incrementAndGet() },
                    onSignOut = {}
                )
            }
        }
        composeTestRule.assertControlsAreAccessible()

        val context = RuntimeEnvironment.getApplication()
        composeTestRule.onNodeWithText(context.getString(R.string.sync_clear_and_sync)).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.sync_clear_confirm_title))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.sync_clear_data)).performClick()

        assertEquals(1, resyncCalls.get())
    }

    @Test
    fun `storage section confirms removable content and preserves protected data`() {
        val cleanupAction = AtomicReference<StorageCleanupAction>()

        composeTestRule.setContent {
            HReaderTheme {
                StorageSettingsSection(
                    state = StorageUiState(
                        snapshot = StorageSnapshot(
                            appBytes = 2_000L,
                            availableDeviceBytes = 2_000_000_000L,
                            categories = listOf(
                                StorageCategoryUsage(StorageCategory.ARTICLE_DATA, 1_000L, 2),
                                StorageCategoryUsage(StorageCategory.DOWNLOADED_IMAGES, 1_000L, 1)
                            ),
                            articleCount = 1,
                            feedCount = 1,
                            storedContentCount = 1,
                            readingPositionCount = 0
                        )
                    ),
                    onRefresh = {},
                    onCleanup = cleanupAction::set
                )
            }
        }
        composeTestRule.assertControlsAreAccessible()

        val context = RuntimeEnvironment.getApplication()
        composeTestRule.onNodeWithText(context.getString(R.string.storage_remove_images)).performClick()
        composeTestRule.onNodeWithText(
            context.getString(
                R.string.storage_cleanup_confirm_title,
                context.getString(R.string.storage_category_images)
            )
        ).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.storage_cleanup_confirm)).performClick()

        assertEquals(StorageCleanupAction.DOWNLOADED_IMAGES, cleanupAction.get())
    }
}

internal class SettingsSectionsTestApplication : Application()
