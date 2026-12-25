package com.hiosdra.hreader.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class StartupBaselineProfile {
    private val app = ReaderApp(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))

    @get:Rule
    val rule = BaselineProfileRule()

    @Before
    fun setUp() {
        MockServer.reset()
        app.startFresh()
        app.connectToMockServer()
        app.find(By.textContains(UNREAD_TITLES.first()))
    }

    @Test
    fun startupAndArticleList() = rule.collect(packageName = PACKAGE, includeInStartupProfile = true) {
        pressHome()
        startActivityAndWait()
        app.find(By.textContains(UNREAD_TITLES.first()))
    }

    @Test
    fun scrollingAndReading() {
        val unread = ArrayDeque(UNREAD_TITLES)
        rule.collect(packageName = PACKAGE, maxIterations = UNREAD_TITLES.size) {
            pressHome()
            startActivityAndWait()
            app.find(By.desc("Feeds"))
            app.flingList()
            app.open(unread.removeFirst())
            app.flingList()
            app.back()
        }
    }

    private companion object {
        val UNREAD_TITLES = listOf(
            "Krótsza droga do szkoły",
            "Jesienne migracje widać",
            "Projektowanie cyfrowych usług",
            "Niewielkie mokradła"
        )
    }
}
