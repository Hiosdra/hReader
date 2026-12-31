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
class FreshRssPathTest {
    private val app = ReaderApp(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))

    @get:Rule
    val failureScreenshot = object : TestWatcher() {
        override fun failed(e: Throwable, description: Description) =
            app.screenshot("failed-freshrss-${description.methodName}")
    }

    @Before
    fun setUp() {
        app.setAirplaneMode(false)
        app.enableReadingService()
        MockServer.reset()
        app.startFresh()
        app.connectToMockFreshRss()
        app.find(By.textContains(ONLINE_TITLE))
    }

    @After
    fun tearDown() {
        app.setAirplaneMode(false)
        app.disableReadingService()
    }

    @Test
    fun articlesAreSyncedAndReadStatesReachTheServer() {
        app.screenshot("freshrss-list")
        MockServer.awaitImageFetched(OFFLINE_ID)
        app.openWithReadingService(ONLINE_TITLE, ONLINE_TEXT)
        app.screenshot("freshrss-reader")
        app.leaveAndReturn { MockServer.awaitRead(ONLINE_ID) }
        app.back()

        MockServer.awaitPageFetched(OFFLINE_ID)
        app.whileOffline {
            app.find(By.textStartsWith("Offline — showing"))
            app.openWithReadingService(OFFLINE_TITLE, OFFLINE_TEXT)
            app.assertPictureShown(MockServer.OFFLINE_PICTURE_COLOR)
            app.screenshot("freshrss-reader-offline")
            app.back()
            assertFalse(MockServer.isRead(OFFLINE_ID))
        }
        MockServer.awaitRead(OFFLINE_ID)
    }

    private companion object {
        const val ONLINE_ID = 1002L
        const val ONLINE_TITLE = "Krótsza droga do szkoły"
        const val ONLINE_TEXT = "Uczestnicy zaznaczali miejsca"
        const val OFFLINE_ID = 1004L
        const val OFFLINE_TITLE = "Jesienne migracje widać"
        const val OFFLINE_TEXT = "Do udziału wystarczy kilka minut"
    }
}
