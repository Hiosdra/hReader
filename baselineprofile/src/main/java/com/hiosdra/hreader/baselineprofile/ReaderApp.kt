package com.hiosdra.hreader.baselineprofile

import android.app.UiAutomation
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Point
import android.net.wifi.WifiManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import kotlin.math.abs

internal const val PACKAGE = "com.hiosdra.hreader"

internal class ReaderApp(private val device: UiDevice) {
    fun startFresh() {
        device.executeShellCommand("pm clear $PACKAGE")
        device.executeShellCommand("pm grant $PACKAGE android.permission.POST_NOTIFICATIONS")
        start()
    }

    fun start() = launch(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    fun leaveAndReturn(whileAway: () -> Unit) {
        device.pressHome()
        whileAway()
        launch(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun launch(flags: Int) {
        val context = InstrumentationRegistry.getInstrumentation().context
        val intent = checkNotNull(context.packageManager.getLaunchIntentForPackage(PACKAGE))
        context.startActivity(intent.addFlags(flags))
        find(By.pkg(PACKAGE).depth(0))
    }

    fun stop() {
        device.executeShellCommand("am force-stop $PACKAGE")
    }

    fun connectToMockServer(address: String = MockServer.ADDRESS) {
        tap(By.text("Miniflux"))
        enterText(address)
        finishSetup(secretLabel = "API token")
    }

    fun connectToMockFreshRss() {
        tap(By.textStartsWith("FreshRSS"))
        enterText(MockServer.ADDRESS, field = 0, fieldCount = 2)
        enterText(MockServer.USERNAME, field = 1, fieldCount = 2)
        finishSetup(secretLabel = "API password")
    }

    private fun finishSetup(secretLabel: String) {
        tap(By.text(secretLabel))
        val save = By.text("Save")
        find(save)
        enterText(MockServer.TOKEN)
        tap(save)
        tap(By.text("Test connection"))
        tap(By.text("Start reading"))
        tap(By.textStartsWith("Don’t send"))
        tap(By.text("Save choice and continue"))
    }

    fun open(title: String) {
        tap(By.textContains(title))
        find(By.desc("Back"))
    }

    fun open(title: String, expectedText: String) {
        open(title)
        find(By.textContains(expectedText))
    }

    fun openWithReadingService(title: String, expectedText: String) {
        open(title)
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (!ReadingService.canRead(expectedText)) {
            check(System.currentTimeMillis() < deadline) { "The reading service cannot read: $expectedText" }
            Thread.sleep(SERVICE_POLL_MILLIS)
        }
    }

    fun back() {
        tap(By.desc("Back"))
        find(By.desc("Feeds"))
    }

    fun search(query: String) {
        tap(By.desc("Search"))
        enterText(query)
    }

    fun closeSearch() = tap(By.desc("Close search"))

    fun setAirplaneMode(enabled: Boolean) {
        device.executeShellCommand("cmd connectivity airplane-mode ${if (enabled) "enable" else "disable"}")
    }

    fun whileOffline(block: () -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().context
        val wifiEnabled = context.getSystemService(WifiManager::class.java)?.isWifiEnabled == true
        try {
            if (wifiEnabled) device.executeShellCommand("svc wifi disable")
            setAirplaneMode(true)
            block()
        } finally {
            setAirplaneMode(false)
            if (wifiEnabled) device.executeShellCommand("svc wifi enable")
        }
    }

    fun enableReadingService() {
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val testPackage = InstrumentationRegistry.getInstrumentation().context.packageName
        val service = "$testPackage/${ReadingService::class.java.name}"
        device.executeShellCommand("settings put secure enabled_accessibility_services $service")
        device.executeShellCommand("settings put secure accessibility_enabled 1")
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (!ReadingService.isConnected) {
            check(System.currentTimeMillis() < deadline) { "The reading service never started" }
            Thread.sleep(SERVICE_POLL_MILLIS)
        }
    }

    fun disableReadingService() {
        device.executeShellCommand("settings delete secure enabled_accessibility_services")
        device.executeShellCommand("settings put secure accessibility_enabled 0")
    }

    fun setFontScale(scale: Float) {
        device.executeShellCommand("settings put system font_scale $scale")
        device.waitForIdle()
    }

    fun flingList() {
        val centre = Point(device.displayWidth / 2, device.displayHeight / 2)
        device.swipe(centre.x, centre.y * 3 / 2, centre.x, centre.y / 2, SWIPE_STEPS)
        device.waitForIdle()
        device.swipe(centre.x, centre.y / 2, centre.x, centre.y * 3 / 2, SWIPE_STEPS)
        device.waitForIdle()
    }

    fun find(selector: BySelector): UiObject2 =
        checkNotNull(device.wait(Until.findObject(selector), TIMEOUT_MILLIS)) { "Not on screen: $selector" }

    private fun enterText(value: String, field: Int = 0, fieldCount: Int = 1) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (true) {
            val entered = try {
                textFields(fieldCount)[field].text = value
                device.waitForIdle()
                textFields(fieldCount)[field].text.orEmpty().shows(value)
            } catch (_: StaleObjectException) {
                false
            }
            if (entered) return
            check(System.currentTimeMillis() < deadline) { "Text field $field did not accept the text" }
        }
    }

    private fun String.shows(value: String): Boolean =
        this == value || (length == value.length && all { it == PASSWORD_MASK })

    private fun textFields(count: Int): List<UiObject2> {
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (true) {
            val fields = device.findObjects(TEXT_FIELD)
            if (fields.size >= count) return fields
            check(System.currentTimeMillis() < deadline) { "Only ${fields.size} of $count text fields on screen" }
            device.waitForIdle()
        }
    }

    fun assertGone(selector: BySelector) =
        check(device.wait(Until.gone(selector), TIMEOUT_MILLIS)) { "Still on screen: $selector" }

    fun assertPictureShown(color: Int) {
        val file = File(InstrumentationRegistry.getInstrumentation().context.cacheDir, "picture.png")
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (!(device.takeScreenshot(file) && showsColor(file, color))) {
            check(System.currentTimeMillis() < deadline) { "The picture is not on screen" }
            Thread.sleep(PICTURE_POLL_MILLIS)
        }
    }

    private fun showsColor(screenshot: File, color: Int): Boolean {
        val bitmap = checkNotNull(BitmapFactory.decodeFile(screenshot.path))
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.count { it.isCloseTo(color) } > pixels.size / PICTURE_PIXEL_SHARE
    }

    private fun Int.isCloseTo(color: Int): Boolean =
        abs(Color.red(this) - Color.red(color)) <= COLOR_TOLERANCE &&
            abs(Color.green(this) - Color.green(color)) <= COLOR_TOLERANCE &&
            abs(Color.blue(this) - Color.blue(color)) <= COLOR_TOLERANCE

    fun screenshot(name: String) {
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        device.waitForIdle()
        device.takeScreenshot(File(directory, "$name.png"))
    }

    private fun tap(selector: BySelector) = find(selector).click()

    private companion object {
        const val TIMEOUT_MILLIS = 30_000L
        const val SERVICE_POLL_MILLIS = 100L
        const val PICTURE_POLL_MILLIS = 500L
        const val PICTURE_PIXEL_SHARE = 500
        const val COLOR_TOLERANCE = 6
        const val SWIPE_STEPS = 12
        const val PASSWORD_MASK = '•'
        val TEXT_FIELD: BySelector = By.clazz("android.widget.EditText")
    }
}
