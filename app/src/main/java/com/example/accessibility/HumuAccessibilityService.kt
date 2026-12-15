package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.agent.HumuLiveAgentRuntime
import com.example.overlay.FloatingDotOverlayController

class HumuAccessibilityService : AccessibilityService() {

    private var overlayController: FloatingDotOverlayController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        HumuAccessibilityBridge.attach(this)
        val runtime = HumuLiveAgentRuntime.getInstance(applicationContext)
        overlayController?.destroy()
        overlayController = FloatingDotOverlayController(this, runtime).apply {
            startObserving()
        }
        Log.d(TAG, "HUMU Accessibility Service connected with background dot overlay")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg.isNotBlank() && pkg != packageName) {
            HumuAccessibilityBridge.updateActivePackage(pkg)
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "HUMU Accessibility Service interrupted")
    }

    override fun onDestroy() {
        overlayController?.destroy()
        overlayController = null
        HumuAccessibilityBridge.detach()
        super.onDestroy()
    }

    fun performScroll(direction: ScrollDirection): Boolean {
        val metrics = resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()

        val path = Path()
        when (direction) {
            ScrollDirection.DOWN -> {
                path.moveTo(w * 0.5f, h * 0.75f)
                path.lineTo(w * 0.5f, h * 0.24f)
            }
            ScrollDirection.UP -> {
                path.moveTo(w * 0.5f, h * 0.26f)
                path.lineTo(w * 0.5f, h * 0.76f)
            }
            ScrollDirection.RIGHT -> {
                path.moveTo(w * 0.80f, h * 0.5f)
                path.lineTo(w * 0.20f, h * 0.5f)
            }
            ScrollDirection.LEFT -> {
                path.moveTo(w * 0.20f, h * 0.5f)
                path.lineTo(w * 0.80f, h * 0.5f)
            }
        }

        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 260L))
            .build()
        val dispatched = dispatchGesture(gesture, null, null)
        if (dispatched) {
            HumuAccessibilityBridge.updateActionStatus("Scrolled ${direction.name.lowercase()}")
        }
        return dispatched
    }

    fun tapText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val normalized = query.trim().lowercase()
        if (normalized.isEmpty()) return false

        val matchedNode = findBestNodeByText(root, normalized, preferClickable = true)
            ?: findBestNodeByText(root, normalized, preferClickable = false)
            ?: return false
        val clicked = clickNodeOrParent(matchedNode)
        if (clicked) {
            HumuAccessibilityBridge.updateActionStatus("Tapped '$query'")
        } else {
            val rect = Rect()
            matchedNode.getBoundsInScreen(rect)
            if (!rect.isEmpty) {
                return tapCoordinates(rect.centerX().toFloat(), rect.centerY().toFloat())
            }
        }
        return clicked
    }

    fun tapCoordinates(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
            .build()
        val dispatched = dispatchGesture(gesture, null, null)
        if (dispatched) {
            HumuAccessibilityBridge.updateActionStatus("Tapped screen")
        }
        return dispatched
    }

    fun typeIntoFocusedOrEditable(text: String, autoSubmit: Boolean = false): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findEditableNode(root) ?: return false
        target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok) {
            if (autoSubmit) {
                var submitted = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    submitted = target.performAction(
                        AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id
                    )
                }
                if (!submitted) {
                    val sendBtn = findBestNodeByText(root, "send", preferClickable = true)
                        ?: findBestNodeByText(root, "go", preferClickable = true)
                        ?: findBestNodeByText(root, "search", preferClickable = true)
                    if (sendBtn != null) {
                        clickNodeOrParent(sendBtn)
                    }
                }
            }
            HumuAccessibilityBridge.updateActionStatus("Typed text")
        }
        return ok
    }

    fun readScreenSummary(maxItems: Int = 28): String {
        val root = rootInActiveWindow ?: return ""
        val items = LinkedHashSet<String>()
        collectReadableText(root, items, maxItems, includeRoleHints = false)
        return items.joinToString(". ")
    }

    fun readRichScreenContext(maxItems: Int = 40): String {
        val root = rootInActiveWindow ?: return ""
        val items = LinkedHashSet<String>()
        collectReadableText(root, items, maxItems, includeRoleHints = true)
        return items.joinToString(" | ")
    }

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK).also {
        if (it) HumuAccessibilityBridge.updateActionStatus("Back")
    }

    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME).also {
        if (it) HumuAccessibilityBridge.updateActionStatus("Home")
    }

    fun openRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS).also {
        if (it) HumuAccessibilityBridge.updateActionStatus("Recents")
    }

    fun openNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS).also {
        if (it) HumuAccessibilityBridge.updateActionStatus("Notifications")
    }

    fun openQuickSettings(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS).also {
        if (it) HumuAccessibilityBridge.updateActionStatus("Quick Settings")
    }

    fun openPowerDialog(): Boolean = performGlobalAction(GLOBAL_ACTION_POWER_DIALOG).also {
        if (it) HumuAccessibilityBridge.updateActionStatus("Power Menu")
    }

    fun takeScreenshotCompat(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT).also {
                if (it) HumuAccessibilityBridge.updateActionStatus("Screenshot captured")
            }
        } else {
            false
        }
    }

    fun lockScreenCompat(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN).also {
                if (it) HumuAccessibilityBridge.updateActionStatus("Screen locked")
            }
        } else {
            false
        }
    }

    private fun findBestNodeByText(
        node: AccessibilityNodeInfo,
        query: String,
        preferClickable: Boolean
    ): AccessibilityNodeInfo? {
        val text = node.text?.toString()?.lowercase().orEmpty()
        val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
        val matches = text == query || desc == query || text.contains(query) || desc.contains(query)
        if (matches && (!preferClickable || node.isClickable || hasClickableAncestor(node))) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val match = findBestNodeByText(child, query, preferClickable)
            if (match != null) return match
        }
        return null
    }

    private fun hasClickableAncestor(node: AccessibilityNodeInfo): Boolean {
        var parent = node.parent
        var depth = 0
        while (parent != null && depth < 4) {
            if (parent.isClickable) return true
            parent = parent.parent
            depth++
        }
        return false
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo?): Boolean {
        var current = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
            depth++
        }
        return node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    private fun findEditableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findEditableNode(child)
            if (found != null) return found
        }
        if (node.isEditable) return node
        return null
    }

    private fun collectReadableText(
        node: AccessibilityNodeInfo,
        collector: MutableSet<String>,
        limit: Int,
        includeRoleHints: Boolean
    ) {
        if (collector.size >= limit) return
        val rawText = node.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val rawDesc = node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val label = rawText ?: rawDesc
        if (label != null && label.length in 2..360) {
            val formatted = when {
                !includeRoleHints -> label
                node.isEditable -> "[Input: $label]"
                node.isClickable && label.length <= 40 -> "[Btn: $label]"
                else -> label
            }
            collector.add(formatted)
        }
        for (i in 0 until node.childCount) {
            if (collector.size >= limit) break
            val child = node.getChild(i) ?: continue
            collectReadableText(child, collector, limit, includeRoleHints)
        }
    }

    companion object {
        private const val TAG = "HumuAccessibility"
    }
}
