package com.hiosdra.hreader.presentation.article

import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.ActionMode
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.R
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val TRANSIENT_JAVASCRIPT_ATTEMPTS = 3
private const val TRANSIENT_JAVASCRIPT_RETRY_DELAY_MS = 50L

private const val HEIGHT_FALLBACK_DELAY_MS = 500L
private const val HEIGHT_FALLBACK_ATTEMPTS = 20

private val ACCESSIBILITY_REBUILDS = listOf(
    1_500L to "document.body.setAttribute('role','article')",
    4_000L to "document.body.removeAttribute('role')"
)

internal enum class ReaderGestureDirection {
    Horizontal,
    Vertical
}

internal fun readerWebViewIsScrollable(contentHeightPx: Float, viewportHeightPx: Float): Boolean =
    viewportHeightPx > 0f && contentHeightPx > viewportHeightPx

internal fun readerWebViewScrollbarThumbFraction(
    contentHeightPx: Float,
    viewportHeightPx: Float
): Float =
    if (!readerWebViewIsScrollable(contentHeightPx, viewportHeightPx)) {
        1f
    } else {
        (viewportHeightPx / contentHeightPx).coerceIn(0f, 1f)
    }

internal fun readerWebViewScrollProgress(
    scrollY: Int,
    contentHeightPx: Float,
    viewportHeightPx: Float
): Float {
    if (!readerWebViewIsScrollable(contentHeightPx, viewportHeightPx)) return 0f
    val maxScrollPx = (contentHeightPx - viewportHeightPx).coerceAtLeast(1f)
    return (scrollY.toFloat() / maxScrollPx).coerceIn(0f, 1f)
}

internal class ReaderWebViewScrollProgressReporter(
    private val onChanged: (progress: Float, isScrollable: Boolean, thumbFraction: Float) -> Unit
) {
    private var lastProgress = -1f
    private var lastScrollable = false
    private var lastThumbFraction = 1f
    private var lastReportedAt = 0L

    fun update(webView: ReaderWebView): Float {
        if (webView.isReleased) return 0f
        val density = webView.resources.displayMetrics.density
        val contentHeightPx = webView.contentHeight * density
        val viewportHeightPx = webView.height.toFloat()
        val isScrollable = readerWebViewIsScrollable(contentHeightPx, viewportHeightPx)
        val thumbFraction = readerWebViewScrollbarThumbFraction(contentHeightPx, viewportHeightPx)
        val progress = readerWebViewScrollProgress(
            scrollY = webView.scrollY,
            contentHeightPx = contentHeightPx,
            viewportHeightPx = viewportHeightPx
        )
        val now = SystemClock.elapsedRealtime()
        if (
            isScrollable != lastScrollable ||
            abs(progress - lastProgress) >= 0.01f ||
            abs(thumbFraction - lastThumbFraction) >= 0.01f ||
            now - lastReportedAt >= 500L
        ) {
            lastProgress = progress
            lastScrollable = isScrollable
            lastThumbFraction = thumbFraction
            lastReportedAt = now
            onChanged(progress, isScrollable, thumbFraction)
        }
        return progress
    }
}

internal fun readerGestureDirection(
    deltaX: Float,
    deltaY: Float,
    touchSlop: Float
): ReaderGestureDirection? {
    val absoluteX = abs(deltaX)
    val absoluteY = abs(deltaY)
    if (maxOf(absoluteX, absoluteY) <= touchSlop) return null

    val directionalBias = 1.25f
    return when {
        absoluteX > absoluteY * directionalBias -> ReaderGestureDirection.Horizontal
        absoluteY > absoluteX * directionalBias -> ReaderGestureDirection.Vertical
        else -> null
    }
}

internal class ArticleWebViewScrollController {
    private var webView: ReaderWebView? = null
    private var scrollTarget: ArticleWebViewScrollTarget? = null
    private var fractionalScrollY = 0f

    internal fun attach(webView: ReaderWebView) {
        if (this.webView === webView) return
        this.webView = webView
        scrollTarget = object : ArticleWebViewScrollTarget {
            override val scrollY: Int
                get() = webView.scrollY

            override fun scrollBy(deltaY: Int) {
                webView.scrollBy(0, deltaY)
            }
        }
        fractionalScrollY = 0f
    }

    internal fun attachForTest(scrollTarget: ArticleWebViewScrollTarget) {
        webView = null
        this.scrollTarget = scrollTarget
        fractionalScrollY = 0f
    }

    internal fun detach(webView: ReaderWebView) {
        if (this.webView !== webView) return
        this.webView = null
        scrollTarget = null
        fractionalScrollY = 0f
    }

    suspend fun firstVisibleParagraphText(visibleTopPx: Int): String? {
        val view = webView?.takeUnless { it.isReleased } ?: return null
        return decodeJavascriptString(
            view.evaluateTransientJavascript(firstVisibleParagraphScript(visibleTopPx))
        )
    }

    fun consumeComposeScrollDelta(deltaY: Float): Float {
        val target = scrollTarget ?: return 0f
        val requestedScrollY = -deltaY + fractionalScrollY
        val requestedScrollYPx = requestedScrollY.roundToInt()
        if (requestedScrollYPx == 0) {
            fractionalScrollY = requestedScrollY
            return 0f
        }

        val previousScrollY = target.scrollY
        target.scrollBy(requestedScrollYPx)
        val consumedScrollYPx = target.scrollY - previousScrollY
        fractionalScrollY = if (consumedScrollYPx == requestedScrollYPx) {
            requestedScrollY - requestedScrollYPx
        } else {
            0f
        }
        return -consumedScrollYPx.toFloat()
    }
}

internal interface ArticleWebViewScrollTarget {
    val scrollY: Int

    fun scrollBy(deltaY: Int)
}

@Composable
internal fun ReaderWebViewError(
    modifier: Modifier = Modifier,
    onRetry: () -> Unit
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.article_web_error), textAlign = TextAlign.Center)
            TextButton(onClick = onRetry) { Text(stringResource(R.string.article_try_again)) }
        }
    }
}

internal class ReaderWebView(context: Context) : WebView(context) {
    init {
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
    }

    private var released = false
    private var heightObservation: HeightObservation? = null
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var touchInProgress = false
    private var pagerGestureDirection: ReaderGestureDirection? = null
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    internal var loadedContentTopInsetPx: Int = 0
    internal var pageLoadRestoreScrollY: Int = 0
    internal var contentLayoutReady: Boolean = false

    var allowScroll: Boolean = true
    var protectVerticalScrollFromPager: Boolean = false
        set(value) {
            field = value
            if (!value) {
                parent?.requestDisallowInterceptTouchEvent(false)
                clearTouchState()
            }
        }

    val isReleased: Boolean
        get() = released

    var wideContentRanges: List<ClosedFloatingPointRange<Float>> = emptyList()
    var onContentSettled: (() -> Unit)? = null
    private var touchesWideContent = false

    var readAloudSelectionLabel: String? = null
    var onReadAloudSelection: ((String) -> Unit)? = null

    suspend fun evaluateTransientJavascript(script: String): String? =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                post { if (!released) settings.javaScriptEnabled = false }
            }
            evaluateTransientJavascript(script) { result ->
                if (continuation.isActive) continuation.resume(result)
            }
        }

    fun evaluateTransientJavascript(script: String, onResult: (String?) -> Unit) {
        if (released) {
            onResult(null)
            return
        }
        settings.javaScriptEnabled = true
        attemptTransientJavascript(script, TRANSIENT_JAVASCRIPT_ATTEMPTS, onResult)
    }

    private fun attemptTransientJavascript(script: String, remainingAttempts: Int, onResult: (String?) -> Unit) {
        evaluateJavascript(script) { result ->
            if (released) {
                onResult(null)
                return@evaluateJavascript
            }
            val evaluated = result?.takeUnless { it == "null" }
            if (evaluated == null && remainingAttempts > 1) {
                postDelayed({
                    if (released) onResult(null) else attemptTransientJavascript(script, remainingAttempts - 1, onResult)
                }, TRANSIENT_JAVASCRIPT_RETRY_DELAY_MS)
                return@evaluateJavascript
            }
            settings.javaScriptEnabled = false
            onResult(evaluated)
        }
    }

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? =
        super.startActionMode(withReadAloudAction(callback))

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? =
        super.startActionMode(withReadAloudAction(callback), type)

    private fun withReadAloudAction(callback: ActionMode.Callback?): ActionMode.Callback? {
        val label = readAloudSelectionLabel ?: return callback
        if (callback == null || onReadAloudSelection == null) return callback
        return ReadAloudActionModeCallback(callback, label, ::readSelectedParagraphAloud)
    }

    private fun readSelectedParagraphAloud(mode: ActionMode) {
        evaluateTransientJavascript(SELECTED_PARAGRAPH_SCRIPT) { result ->
            mode.finish()
            decodeJavascriptString(result)
                ?.takeIf(String::isNotBlank)
                ?.let { text -> onReadAloudSelection?.invoke(text) }
        }
    }

    fun postIfActive(action: () -> Unit) {
        if (released) return
        post {
            if (!released) action()
        }
    }

    private inner class HeightObservation(
        private val onChanged: (Int, Boolean) -> Unit
    ) : VisualStateCallback(), Runnable {
        private val tracker = ContentHeightTracker(ceil(resources.displayMetrics.density).toInt())
        private var remainingFallbacks = HEIGHT_FALLBACK_ATTEMPTS

        override fun onComplete(requestId: Long) {
            if (isActive()) settle()
        }

        override fun run() {
            if (!isActive()) return
            settle()
            remainingFallbacks -= 1
            if (contentHeight <= 0 && remainingFallbacks > 0) postDelayed(this, HEIGHT_FALLBACK_DELAY_MS)
        }

        fun onDrawn() {
            tracker.update(contentHeightPx())?.let { update ->
                postIfActive { if (isActive() && tracker.isLatest(update)) deliver(update) }
            }
        }

        private fun settle() {
            tracker.layoutReady = true
            tracker.update(contentHeightPx())?.let(::deliver)
        }

        private fun deliver(update: ContentHeightUpdate) {
            onChanged(update.heightPx, update.settled)
            if (update.settled) onContentSettled?.invoke()
        }

        private fun isActive() = !released && heightObservation === this
    }

    private val accessibilityRebuilds = ACCESSIBILITY_REBUILDS.map { (delayMillis, script) ->
        delayMillis to Runnable { evaluateTransientJavascript(script) {} }
    }

    fun scheduleAccessibilityRebuilds() {
        cancelAccessibilityRebuilds()
        if (released || context.getSystemService(AccessibilityManager::class.java)?.isEnabled != true) return
        accessibilityRebuilds.forEach { (delayMillis, rebuild) -> postDelayed(rebuild, delayMillis) }
    }

    private fun cancelAccessibilityRebuilds() = accessibilityRebuilds.forEach { (_, rebuild) -> removeCallbacks(rebuild) }

    private fun contentHeightPx(): Int = (contentHeight * resources.displayMetrics.density).roundToInt()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        heightObservation?.onDrawn()
    }

    fun observeLoadingHeight(onHeightChanged: (Int) -> Unit) {
        cancelContentHeightUpdates()
        heightObservation = HeightObservation { height, _ -> onHeightChanged(height) }
    }

    fun observeLoadedHeight(onHeightChanged: (Int, Boolean) -> Unit) {
        cancelContentHeightUpdates()
        if (released) return
        val observation = HeightObservation(onHeightChanged)
        heightObservation = observation
        postVisualStateCallback(0L, observation)
        postDelayed(observation, HEIGHT_FALLBACK_DELAY_MS)
    }

    fun cancelContentHeightUpdates() {
        heightObservation?.let(::removeCallbacks)
        heightObservation = null
        cancelAccessibilityRebuilds()
    }

    fun releaseResources() {
        if (released) return
        released = true
        clearCallbacksAndClients()
        stopLoading()
        removeAllViews()
        destroy()
    }

    internal fun destroyAfterRenderProcessGone() {
        if (released) return
        released = true
        clearCallbacksAndClients()
        (parent as? ViewGroup)?.removeView(this)
        destroy()
    }

    private fun clearCallbacksAndClients() {
        parent?.requestDisallowInterceptTouchEvent(false)
        clearTouchState()
        cancelContentHeightUpdates()
        setOnScrollChangeListener(null)
        setOnLongClickListener(null)
        onReadAloudSelection = null
        onContentSettled = null
        webViewClient = WebViewClient()
        webChromeClient = null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val clickDetected = event.actionMasked == MotionEvent.ACTION_UP &&
            touchInProgress &&
            abs(event.x - initialTouchX) <= touchSlop &&
            abs(event.y - initialTouchY) <= touchSlop

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                initialTouchX = event.x
                initialTouchY = event.y
                touchInProgress = true
                pagerGestureDirection = null
                touchesWideContent = isWideContentAt(event.y)
                parent?.requestDisallowInterceptTouchEvent(protectVerticalScrollFromPager || touchesWideContent)
            }
            MotionEvent.ACTION_MOVE -> {
                if ((protectVerticalScrollFromPager || touchesWideContent) && pagerGestureDirection == null) {
                    pagerGestureDirection = readerGestureDirection(
                        deltaX = event.x - initialTouchX,
                        deltaY = event.y - initialTouchY,
                        touchSlop = touchSlop
                    )
                    if (parentShouldTakeOver(pagerGestureDirection)) {
                        parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }

        val handled = try {
            super.onTouchEvent(event)
        } finally {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                clearTouchState()
            }
        }
        if (clickDetected) performClick()
        return handled
    }

    private fun isWideContentAt(viewY: Float): Boolean {
        val documentY = (viewY + scrollY) / resources.displayMetrics.density
        return wideContentRanges.any { documentY in it }
    }

    private fun parentShouldTakeOver(direction: ReaderGestureDirection?): Boolean = when (direction) {
        ReaderGestureDirection.Horizontal -> !touchesWideContent
        ReaderGestureDirection.Vertical -> !protectVerticalScrollFromPager
        null -> false
    }

    private fun clearTouchState() {
        touchInProgress = false
        touchesWideContent = false
        pagerGestureDirection = null
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDetachedFromWindow() {
        parent?.requestDisallowInterceptTouchEvent(false)
        clearTouchState()
        super.onDetachedFromWindow()
    }

    override fun scrollTo(x: Int, y: Int) {
        if (isReleased) return
        super.scrollTo(x, if (allowScroll) y else 0)
    }

    override fun scrollBy(x: Int, y: Int) {
        if (isReleased) return
        super.scrollBy(x, if (allowScroll) y else 0)
    }
}
