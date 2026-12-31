package com.hiosdra.hreader.baselineprofile

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrivateCertificateTest {
    private val app = ReaderApp(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))

    @get:Rule
    val failureScreenshot = object : TestWatcher() {
        override fun failed(e: Throwable, description: Description) = app.screenshot("failed-${description.methodName}")
    }

    @Test
    fun aServerWithACertificateFromAnInstalledAuthorityIsAccepted() {
        app.setAirplaneMode(false)
        MockServer.reset()
        app.startFresh()
        app.connectToMockServer(MockServer.SECURE_ADDRESS)
        app.find(By.textContains(ARTICLE_TITLE))
    }

    private companion object {
        const val ARTICLE_TITLE = "Krótsza droga do szkoły"
    }
}
