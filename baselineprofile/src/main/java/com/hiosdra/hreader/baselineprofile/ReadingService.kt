package com.hiosdra.hreader.baselineprofile

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class ReadingService : AccessibilityService() {
    override fun onServiceConnected() {
        connected = this
    }

    override fun onDestroy() {
        connected = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    companion object {
        @Volatile
        private var connected: ReadingService? = null

        val isConnected: Boolean
            get() = connected != null

        fun canRead(text: String): Boolean = connected?.rootInActiveWindow?.shows(text) == true

        private fun AccessibilityNodeInfo.shows(expected: String): Boolean =
            (isVisibleToUser || isEmbeddedViewHolder) &&
                (text?.contains(expected) == true || (0 until childCount).any { getChild(it)?.shows(expected) == true })

        private val AccessibilityNodeInfo.isEmbeddedViewHolder: Boolean
            get() = className?.endsWith("AndroidViewHolder") == true
    }
}
