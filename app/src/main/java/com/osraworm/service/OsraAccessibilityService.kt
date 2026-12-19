package com.osraworm.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * The accessibility service that performs taps, scrolls and typing on the
 * AI's behalf, and exposes the visible screen text as context.
 *
 * It holds no logic: everything routes through [AccessibilityController] so
 * the pipeline can use it from any component. The user must enable it once
 * in Settings > Accessibility; the UI links there.
 */
class OsraAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityController.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Content changes are observed only to keep the controller's cached
        // window fresh; the pipeline reads the tree on demand instead of
        // reacting to every event, which would burn CPU on busy screens.
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        AccessibilityController.detach()
        super.onDestroy()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        AccessibilityController.detach()
        return super.onUnbind(intent)
    }
}
