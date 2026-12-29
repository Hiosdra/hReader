package com.hiosdra.hreader.presentation.article

import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.ActionMode
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeProvider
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
import kotlin.math.roundToInt

private const val ACCESSIBILITY_REVEAL_TIMEOUT_MS = 3_000L
private const val TRANSIENT_JAVASCRIPT_ATTEMPTS = 3
private const val TRANSIENT_JAVASCRIPT_RETRY_DELAY_MS = 50L

private const val CONTENT_HEIGHT_UPDATE_ATTEMPTS = 40
private const val CONTENT_HEIGHT_UPDATE_INITIAL_DELAY_MS = 32L
private const val CONTENT_HEIGHT_UPDATE_MIDDLE_DELAY_MS = 120L
private const val CONTENT_HEIGHT_UPDATE_FINAL_DELAY_MS = 300L
private const val CONTENT_HEIGHT_STABLE_SAMPLES = 2

private fun contentHeightUpdateDelayMs(attempts: Int): Long = when {
    attempts < 10 -> CONTENT_HEIGHT_UPDATE_INITIAL_DELAY_MS
    attempts < 20 -> CONTENT_HEIGHT_UPDATE_MIDDLE_DELAY_MS
    else -> CONTENT_HEIGHT_UPDATE_FINAL_DELAY_MS
}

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

internal fun contentHeightIsSettled(
    previousHeightPx: Int,
    candidateHeightPx: Int,
    stableSamples: Int,
    requiredStableSamples: Int = CONTENT_HEIGHT_STABLE_SAMPLES
): Boolean = candidateHeightPx > 0 &&
    candidateHeightPx == previousHeightPx &&
    stableSamples >= requiredStableSamples

internal data class ContentHeightUpdate(
    val heightPx: Int,
    val settled: Boolean
)

internal class ContentHeightStabilityTracker(
    private val requiredStableSamples: Int = CONTENT_HEIGHT_STABLE_SAMPLES
) {
    private var lastHeightPx = 0
    private var stableSamples = 0
    private var reportedHeightPx = 0
    private var reportedSettled = false

    fun update(candidateHeightPx: Int, loading: Boolean = false): ContentHeightUpdate? {
        if (candidateHeightPx <= 0) return null
        if (loading) {
            lastHeightPx = candidateHeightPx
            stableSamples = 0
        } else if (candidateHeightPx == lastHeightPx) {
            stableSamples += 1
        } else {
            lastHeightPx = candidateHeightPx
            stableSamples = 1
        }
        val settled = contentHeightIsSettled(
            previousHeightPx = lastHeightPx,
            candidateHeightPx = candidateHeightPx,
            stableSamples = stableSamples,
            requiredStableSamples = requiredStableSamples
        )
        if (candidateHeightPx == reportedHeightPx && settled == reportedSettled) return null
        reportedHeightPx = candidateHeightPx
        reportedSettled = settled
        return ContentHeightUpdate(candidateHeightPx, settled)
    }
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
    private var contentHeightUpdateRunnable: Runnable? = null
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

    internal var isWithheldFromAccessibility = false
        private set
    private val revealAfterTimeout = Runnable { revealToAccessibility() }

    fun withholdFromAccessibilityWhileLoading() {
        if (released) return
        isWithheldFromAccessibility = true
        removeCallbacks(revealAfterTimeout)
        postDelayed(revealAfterTimeout, ACCESSIBILITY_REVEAL_TIMEOUT_MS)
    }

    fun revealToAccessibility() {
        removeCallbacks(revealAfterTimeout)
        if (!isWithheldFromAccessibility) return
        isWithheldFromAccessibility = false
        if (released || !isAttachedToWindow) return
        val accessibility = context.getSystemService(AccessibilityManager::class.java)
        if (accessibility?.isEnabled != true) return
        sendAccessibilityEventUnchecked(
            AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED).apply {
                contentChangeTypes = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
            }
        )
    }

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider? =
        if (isWithheldFromAccessibility) null else super.getAccessibilityNodeProvider()

    private var loadingHeightCallback: ((Int) -> Unit)? = null

    fun observeLoadingHeight(callback: (Int) -> Unit) {
        val tracker = ContentHeightStabilityTracker()
        loadingHeightCallback = { height ->
            tracker.update(height, loading = true)?.let { update ->
                val observer = loadingHeightCallback
                postIfActive {
                    if (observer === loadingHeightCallback) callback(update.heightPx)
                }
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        loadingHeightCallback?.invoke((contentHeight * resources.displayMetrics.density).roundToInt())
    }

    fun scheduleContentHeightUpdates(onHeightChanged: (Int) -> Unit) {
        scheduleContentHeightUpdatesWithSettled { height, settled ->
            if (settled) onHeightChanged(height)
        }
    }

    fun scheduleContentHeightUpdatesWithSettled(onHeightChanged: (Int, Boolean) -> Unit) {
        if (contentHeightUpdateRunnable != null) return
        val update = object : Runnable {
            private var attempts = 0
            private val stabilityTracker = ContentHeightStabilityTracker()

            override fun run() {
                if (released) return
                val height = (contentHeight * resources.displayMetrics.density).roundToInt()
                stabilityTracker.update(height)?.let { update ->
                    onHeightChanged(update.heightPx, update.settled)
                    if (update.settled) {
                        contentHeightUpdateRunnable = null
                        onContentSettled?.invoke()
                        return
                    }
                }
                if (attempts < CONTENT_HEIGHT_UPDATE_ATTEMPTS) {
                    attempts += 1
                    postDelayed(this, contentHeightUpdateDelayMs(attempts))
                } else {
                    contentHeightUpdateRunnable = null
                }
            }
        }
        contentHeightUpdateRunnable = update
        post(update)
    }

    fun restartContentHeightUpdatesWithSettled(onHeightChanged: (Int, Boolean) -> Unit) {
        cancelContentHeightUpdates()
        scheduleContentHeightUpdatesWithSettled(onHeightChanged)
    }

    fun cancelContentHeightUpdates() {
        loadingHeightCallback = null
        contentHeightUpdateRunnable?.let(::removeCallbacks)
        contentHeightUpdateRunnable = null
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
        removeCallbacks(revealAfterTimeout)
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
