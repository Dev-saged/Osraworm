package com.osraworm.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Bridge between the pipeline and [OsraAccessibilityService].
 *
 * The service registers itself here when the system binds it, so the rest of
 * the app can perform taps, scrolls and text reads without knowing whether
 * the user has enabled the accessibility service yet (they get a spoken
 * prompt to enable it if not).
 */
object AccessibilityController {

    private var service: OsraAccessibilityService? = null

    val isConnected: Boolean get() = service != null

    fun attach(s: OsraAccessibilityService) { service = s }
    fun detach() { service = null }

    /** Flattened text of everything visible, used as the LLM's screen context. */
    fun visibleText(maxChars: Int = 1500): String {
        val root = service?.rootInActiveWindow ?: return ""
        val sb = StringBuilder()
        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (sb.length >= maxChars || depth > 30) return
            node.text?.let { if (it.isNotBlank()) sb.appendLine(it.toString().trim()) }
            node.contentDescription?.let { if (it.isNotBlank()) sb.appendLine(it.toString().trim()) }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { child ->
                    walk(child, depth + 1)
                    child.recycle()
                }
            }
        }
        walk(root, 0)
        return sb.toString().trim()
    }

    /** Taps the center of the first clickable node whose text or id matches [target]. */
    fun click(target: String): Boolean {
        val node = findClickable(target) ?: return false
        val rect = Rect().also { node.getBoundsInScreen(it) }
        return tap(rect.exactCenterX(), rect.exactCenterY())
    }

    /** Types into the focused editable node (chat boxes, search fields, ...). */
    fun type(text: String): Boolean {
        val root = service?.rootInActiveWindow ?: return false
        val editable = findEditable(root) ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return editable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    /** Swipes from [fromYFraction] to [toYFraction] of screen height, vertically centered. */
    suspend fun scroll(fromYFraction: Float, toYFraction: Float): Boolean {
        val s = service ?: return false
        val metrics = s.resources.displayMetrics
        val path = Path().apply {
            moveTo(metrics.widthPixels / 2f, metrics.heightPixels * fromYFraction)
            lineTo(metrics.widthPixels / 2f, metrics.heightPixels * toYFraction)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 250))
            .build()
        return dispatchGesture(s, gesture)
    }

    fun tap(x: Float, y: Float): Boolean {
        val s = service ?: return false
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
            .build()
        return s.dispatchGesture(gesture, null, null)
    }

    fun globalAction(action: Int): Boolean =
        service?.performGlobalAction(action) ?: false

    private fun findClickable(target: String): AccessibilityNodeInfo? {
        val root = service?.rootInActiveWindow ?: return null
        // Try by visible text first, then by view id fragment (e.g. "btn_send").
        root.findAccessibilityNodeInfosByText(target)
            ?.firstOrNull { it.isClickable }
            ?.let { return it }
        root.findAccessibilityNodeInfosByViewId(target)
            ?.firstOrNull { it.isClickable }
            ?.let { return it }
        // Fall back: walk the tree for a clickable ancestor of a text match.
        return root.findAccessibilityNodeInfosByText(target)
            ?.firstNotNullOfOrNull { node ->
                generateSequence(node) { it.parent }
                    .take(5)
                    .firstOrNull { it.isClickable }
            }
    }

    private fun findEditable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (root.isEditable) return root
        for (i in 0 until root.childCount) {
            root.getChild(i)?.let { child ->
                findEditable(child)?.let { return it }
            }
        }
        return null
    }

    /** Gesture dispatch with a completion callback, exposed as a suspend function. */
    private suspend fun dispatchGesture(
        service: AccessibilityService,
        gesture: GestureDescription,
    ): Boolean = suspendCancellableCoroutine { cont ->
        val done = service.dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                if (cont.isActive) cont.resume(true)
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                if (cont.isActive) cont.resume(false)
            }
        }, null)
        if (!done && cont.isActive) cont.resume(false)
    }
}
