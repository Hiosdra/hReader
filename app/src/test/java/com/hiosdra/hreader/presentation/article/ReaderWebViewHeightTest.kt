package com.hiosdra.hreader.presentation.article

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.accessibility.AccessibilityManager
import android.webkit.WebView
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowWebView

@RunWith(RobolectricTestRunner::class)
@Config(
    application = ReaderWebViewHeightTestApplication::class,
    sdk = [35],
    shadows = [HeightReportingShadowWebView::class]
)
class ReaderWebViewHeightTest {
    private lateinit var webView: ReaderWebView
    private lateinit var shadow: HeightReportingShadowWebView
    private val reports = mutableListOf<Pair<Int, Boolean>>()

    @Before
    fun createWebView() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        webView = ReaderWebView(activity)
        activity.setContentView(webView)
        shadowOf(Looper.getMainLooper()).idle()
        shadow = Shadow.extract(webView)
    }

    @After
    fun releaseWebView() = webView.releaseResources()

    @Test
    fun `settles on the visual state and reports later growth when drawn`() {
        shadow.height = 1_000
        observe()
        drawPage()
        assertEquals(listOf(1_000 to false), reports)

        shadow.completeVisualState()
        assertEquals(1_000 to true, reports.last())

        shadow.height = 2_000
        drawPage()
        assertEquals(2_000 to true, reports.last())
        assertEquals(3, reports.size)
    }

    @Test
    fun `a queued draw report does not undo settling`() {
        shadow.height = 1_000
        observe()
        drawWithoutDelivery()
        shadow.completeVisualState()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(1_000 to true), reports)
    }

    @Test
    fun `settles without a visual state or a draw`() {
        observe()
        advance(600)
        assertTrue(reports.isEmpty())

        shadow.height = 1_000
        advance(500)
        assertEquals(listOf(1_000 to true), reports)
    }

    @Test
    fun `an observation replaced by a new page reports nothing`() {
        shadow.height = 1_000
        observe()
        val outdated = shadow.visualStateCallback
        webView.cancelContentHeightUpdates()
        outdated?.onComplete(0L)
        drawPage()
        advance(1_000)
        assertTrue(reports.isEmpty())
    }

    @Test
    fun `rebuilds the accessibility tree twice after settling`() {
        setAccessibilityEnabled(true)
        webView.scheduleAccessibilityRebuilds()
        advance(1_400)
        assertNull(shadow.lastEvaluatedJavascript)
        advance(200)
        assertEquals("document.body.setAttribute('role','article')", shadow.lastEvaluatedJavascript)
        advance(2_500)
        assertEquals("document.body.removeAttribute('role')", shadow.lastEvaluatedJavascript)
    }

    @Test
    fun `leaves the page alone without an accessibility service`() {
        setAccessibilityEnabled(false)
        webView.scheduleAccessibilityRebuilds()
        advance(5_000)
        assertNull(shadow.lastEvaluatedJavascript)
    }

    @Test
    fun `a page replaced before the rebuild is not touched`() {
        setAccessibilityEnabled(true)
        webView.scheduleAccessibilityRebuilds()
        webView.cancelContentHeightUpdates()
        advance(5_000)
        assertNull(shadow.lastEvaluatedJavascript)
    }

    private fun setAccessibilityEnabled(enabled: Boolean) =
        shadowOf(webView.context.getSystemService(AccessibilityManager::class.java)).setEnabled(enabled)

    private fun observe() = webView.observeLoadedHeight { height, settled -> reports += height to settled }

    private fun drawWithoutDelivery() =
        webView.draw(Canvas(Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888)))

    private fun drawPage() {
        drawWithoutDelivery()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun advance(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
}

@Implements(WebView::class)
class HeightReportingShadowWebView : ShadowWebView() {
    var height = 0
    var visualStateCallback: WebView.VisualStateCallback? = null

    @Implementation
    fun getContentHeight(): Int = height

    @Implementation
    fun postVisualStateCallback(requestId: Long, callback: WebView.VisualStateCallback) {
        visualStateCallback = callback
    }

    fun completeVisualState() = visualStateCallback?.onComplete(0L)
}

internal class ReaderWebViewHeightTestApplication : Application()
