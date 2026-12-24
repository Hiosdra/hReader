package com.hiosdra.hreader.baselineprofile

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainPathTest {
    private val app = ReaderApp(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))

    @get:Rule
    val failureScreenshot = object : TestWatcher() {
        override fun failed(e: Throwable, description: Description) = app.screenshot("failed-${description.methodName}")
    }

    @Before
    fun setUp() {
        app.setAirplaneMode(false)
        app.setFontScale(1f)
        MockServer.reset()
        app.startFresh()
        app.connectToMockServer()
        app.find(By.textContains(ONLINE_TITLE))
    }

    @After
    fun tearDown() {
        app.setAirplaneMode(false)
        app.setFontScale(1f)
    }

    @Test
    fun articlesAreSyncedOpenedAndFound() {
        app.screenshot("list")
        app.open(ONLINE_TITLE, ONLINE_TEXT)
        app.screenshot("reader")
        MockServer.awaitRead(ONLINE_ID)
        app.back()

        app.search(SEARCH_QUERY)
        app.find(By.textContains(SEARCH_RESULT_TITLE))
        app.assertGone(By.textContains(OFFLINE_TITLE))
        app.screenshot("search")
        app.closeSearch()
        app.find(By.textContains(OFFLINE_TITLE))
    }

    @Test
    fun readingOfflineReachesTheServerAfterTheNetworkReturns() {
        MockServer.awaitContentFetched(OFFLINE_ID)
        app.setAirplaneMode(true)
        app.find(By.textStartsWith("Offline — showing"))
        app.stop()
        app.start()

        app.open(OFFLINE_TITLE, OFFLINE_TEXT)
        app.screenshot("reader-offline")
        app.back()
        assertFalse(MockServer.isRead(OFFLINE_ID))

        app.setAirplaneMode(false)
        MockServer.awaitRead(OFFLINE_ID)
        app.assertGone(By.textStartsWith("Offline — showing"))
    }

    @Test
    fun theLargestSystemFontKeepsTheAppUsable() {
        app.setFontScale(LARGEST_FONT_SCALE)
        app.start()
        app.find(By.desc("More"))
        app.screenshot("list-largest-font")
        app.open(ONLINE_TITLE, ONLINE_TEXT)
        app.screenshot("reader-largest-font")
        app.back()
    }

    private companion object {
        const val ONLINE_ID = 1012L
        const val ONLINE_TITLE = "Miasto można ochłodzić"
        const val ONLINE_TEXT = "Czujniki wskazały ją na zwykłej ulicy"
        const val OFFLINE_ID = 1011L
        const val OFFLINE_TITLE = "Na tej ulicy pierwszeństwo"
        const val OFFLINE_TEXT = "Zmiana zaczęła się od prostego pytania"
        const val SEARCH_QUERY = "izolacyjny"
        const val SEARCH_RESULT_TITLE = "Nowy materiał izolacyjny"
        const val LARGEST_FONT_SCALE = 2f
    }
}
