package com.hiosdra.hreader.baselineprofile

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test

class ReaderBenchmark {
    @get:Rule
    val benchmark = MacrobenchmarkRule()

    @Test
    fun coldStart() = benchmark.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        startupMode = StartupMode.COLD,
        iterations = 10,
        setupBlock = { pressHome() }
    ) {
        startActivityAndWait()
    }

    @Test
    fun scrollInbox() = benchmark.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        iterations = 10,
        setupBlock = {
            startActivityAndWait()
            check(device.wait(Until.hasObject(By.pkg(PACKAGE).scrollable(true)), 10_000)) {
                "Seed the test device with a scrollable inbox before measuring."
            }
        }
    ) {
        val x = device.displayWidth / 2
        val top = device.displayHeight / 4
        val bottom = 3 * device.displayHeight / 4
        repeat(3) {
            device.swipe(x, bottom, x, top, 20)
            device.waitForIdle()
            device.swipe(x, top, x, bottom, 20)
            device.waitForIdle()
        }
    }

    private companion object {
        const val PACKAGE = "com.hiosdra.hreader"
    }
}
