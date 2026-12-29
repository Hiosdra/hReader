package com.hiosdra.hreader.baselineprofile

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

class ReadingService : AccessibilityService() {
    override fun onServiceConnected() {
        isConnected = true
    }

    override fun onDestroy() {
        isConnected = false
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    companion object {
        @Volatile
        var isConnected = false
            private set
    }
}
