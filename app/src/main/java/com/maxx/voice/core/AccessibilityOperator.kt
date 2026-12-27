/* Android AccessibilityService and UI element matcher */
package com.maxx.voice.core

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.maxx.voice.*
import com.maxx.voice.ui.*
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Matches a spoken target label against visible accessible UI elements.
 * Never invents screen coordinates; returns AmbiguousMatch when multiple
 * elements have similar labels/scores so Maxx can ask the user to clarify.
 */
object ScreenRecognitionEngine {

    private val synonymGroups: List<Set<String>> = listOf(
        setOf("search", "find", "khojo", "khojen", "dhundo"),
        setOf("back", "navigate up", "peeche", "wapas"),
        setOf("send", "bhejo", "post", "submit"),
        setOf("close", "dismiss", "band", "cancel"),
        setOf("settings", "setting", "preferences"),
        setOf("home", "start"),
        setOf("more", "more options", "menu", "options"),
        setOf("play", "chalao"),
        setOf("pause", "roko"),
        setOf("share", "bhejna"),
        setOf("delete", "remove", "trash", "mitao", "hatao"),
        setOf("call", "phone", "dial"),
        setOf("message", "chat", "sms"),
        setOf("next", "agla", "continue", "aage"),
        setOf("previous", "pichla", "prev")
    )

    fun findTarget(
        snapshot: ScreenSnapshot,
        rawQuery: String,
        requireClickableOrFocusable: Boolean = true
    ): TargetMatchResult {
        val query = HinglishNormalizer.normalizeForMatching(rawQuery)
            .removePrefix("the ")
            .removeSuffix(" button")
            .removeSuffix(" icon")
            .trim()
        if (query.isBlank()) {
            return TargetMatchResult.NoMatch("No target name was provided.")
        }

        val candidates = snapshot.elements.filter { el ->
            el.bounds.isValid &&
                el.isEnabled &&
                !el.isPassword &&
                (!requireClickableOrFocusable || el.isClickable || el.isLongClickable || el.isFocusable || el.isEditable)
        }

        if (candidates.isEmpty()) {
            return TargetMatchResult.NoMatch("No interactive accessible elements found on the current screen.")
        }

        val scored = candidates.mapNotNull { el ->
            val score = scoreElement(el, query)
            if (score >= 0.45f) el to score else null
        }.sortedByDescending { it.second }

        if (scored.isEmpty()) {
            // Fall back to any visible element with valid bounds (e.g. text inside a clickable container)
            val anyScored = snapshot.elements
                .filter { it.bounds.isValid && it.isEnabled && !it.isPassword }
                .mapNotNull { el ->
                    val score = scoreElement(el, query)
                    if (score >= 0.55f) el to score else null
                }
                .sortedByDescending { it.second }

            return evaluateScoredCandidates(anyScored, rawQuery)
        }

        return evaluateScoredCandidates(scored, rawQuery)
    }

    private fun evaluateScoredCandidates(
        scored: List<Pair<UiElement, Float>>,
        rawQuery: String
    ): TargetMatchResult {
        if (scored.isEmpty()) {
            return TargetMatchResult.NoMatch("Could not find '$rawQuery' on the current screen.")
        }

        val top = scored.first()
        if (scored.size == 1) {
            return TargetMatchResult.UniqueMatch(top.first, top.second)
        }

        // Deduplicate candidates that share almost identical bounds (nested TextView inside Button)
        val distinct = mutableListOf<Pair<UiElement, Float>>()
        for (pair in scored) {
            val overlapsExisting = distinct.any { existing ->
                val dx = kotlin.math.abs(existing.first.bounds.centerX - pair.first.bounds.centerX)
                val dy = kotlin.math.abs(existing.first.bounds.centerY - pair.first.bounds.centerY)
                dx < 24f && dy < 24f
            }
            if (!overlapsExisting) {
                distinct.add(pair)
            }
        }

        if (distinct.size == 1) {
            return TargetMatchResult.UniqueMatch(distinct.first().first, distinct.first().second)
        }

        val best = distinct[0]
        val runnerUp = distinct[1]

        // If best is significantly stronger than runner-up, treat as unique match
        if (best.second - runnerUp.second >= 0.15f && best.second >= 0.75f) {
            return TargetMatchResult.UniqueMatch(best.first, best.second)
        }

        // Otherwise ask the user to clarify rather than clicking an uncertain target
        val closeMatches = distinct
            .filter { best.second - it.second < 0.15f }
            .take(4)
            .map { it.first }

        return TargetMatchResult.AmbiguousMatch(closeMatches)
    }

    private fun scoreElement(el: UiElement, normalizedQuery: String): Float {
        val text = HinglishNormalizer.normalizeForMatching(el.text)
        val desc = HinglishNormalizer.normalizeForMatching(el.contentDescription)
        val idLabel = el.viewId.substringAfterLast('/').replace('_', ' ').lowercase().trim()

        val labelScore = maxOf(
            scoreField(text, normalizedQuery),
            scoreField(desc, normalizedQuery),
            scoreField(idLabel, normalizedQuery) * 0.85f
        )
        if (labelScore <= 0f) return 0f

        val clickableBonus = if (el.isClickable) 0.05f else 0f
        return (labelScore + clickableBonus).coerceAtMost(1.0f)
    }

    private fun scoreField(field: String, query: String): Float {
        if (field.isBlank() || query.isBlank()) return 0f
        if (field == query) return 1.0f

        val querySynonyms = expandSynonyms(query)
        if (querySynonyms.any { it == field }) return 0.96f

        if (field.startsWith("$query ") || field.endsWith(" $query") || field.contains(" $query ")) {
            return 0.86f
        }
        if (querySynonyms.any { syn -> field == syn || field.startsWith("$syn ") || field.contains(" $syn ") }) {
            return 0.82f
        }
        if (field.contains(query)) {
            return 0.72f
        }
        if (query.length >= 4 && query.contains(field) && field.length >= 3) {
            return 0.60f
        }

        val queryWords = query.split(' ').filter { it.length >= 2 }.toSet()
        val fieldWords = field.split(' ').filter { it.length >= 2 }.toSet()
        if (queryWords.isNotEmpty() && fieldWords.isNotEmpty()) {
            val overlap = queryWords.intersect(fieldWords).size
            if (overlap > 0) {
                return (overlap.toFloat() / queryWords.size.toFloat()) * 0.75f
            }
        }
        return 0f
    }

    private fun expandSynonyms(query: String): Set<String> {
        val group = synonymGroups.firstOrNull { query in it }
        return group ?: setOf(query)
    }

    fun summarizeScreenForSpeech(snapshot: ScreenSnapshot, maxItems: Int = 10): String {
        val appLabel = snapshot.windowTitle.ifBlank {
            snapshot.packageName.substringAfterLast('.').ifBlank { "current app" }
        }
        val texts = snapshot.visibleTexts.take(maxItems)
        if (texts.isEmpty()) {
            return "You are on $appLabel, but no accessible text is visible on this screen."
        }
        return "Screen $appLabel. Visible items: ${texts.joinToString(", ")}."
    }

    fun describeScreenForSpeech(snapshot: ScreenSnapshot): String {
        val appLabel = snapshot.windowTitle.ifBlank {
            snapshot.packageName.substringAfterLast('.').ifBlank { "current app" }
        }
        val buttons = snapshot.clickableElements.filter { it.isButtonLike }.map { it.displayLabel }.distinct().take(6)
        val inputs = snapshot.editableElements.map { it.displayLabel }.distinct().take(4)
        val scrollableCount = snapshot.scrollableElements.size

        val parts = mutableListOf("Current screen is $appLabel.")
        if (buttons.isNotEmpty()) {
            parts.add("Buttons include: ${buttons.joinToString(", ")}.")
        }
        if (inputs.isNotEmpty()) {
            parts.add("Text fields: ${inputs.joinToString(", ")}.")
        }
        if (scrollableCount > 0) {
            parts.add("There ${if (scrollableCount == 1) "is 1 scrollable section" else "are $scrollableCount scrollable sections"}.")
        }
        return parts.joinToString(" ")
    }
}

class MaxxAccessibilityService : AccessibilityService() {

    private val recentNotifications = ArrayDeque<String>(MAX_NOTIFICATIONS)
    private var currentWindowTitle: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef.set(this)
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val title = event.text.joinToString(" ").trim()
                if (title.isNotBlank()) {
                    currentWindowTitle = title
                }
            }
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                val pkg = event.packageName?.toString()?.substringAfterLast('.').orEmpty()
                val body = event.text.joinToString(" ").trim()
                if (body.isNotBlank()) {
                    synchronized(recentNotifications) {
                        if (recentNotifications.size >= MAX_NOTIFICATIONS) {
                            recentNotifications.removeFirst()
                        }
                        val entry = if (pkg.isNotBlank()) "$pkg: $body" else body
                        recentNotifications.addLast(entry)
                    }
                }
            }
        }
    }

    override fun onInterrupt() {
        // Handled cleanly; service remains connected unless unbound.
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instanceRef.get() === this) {
            instanceRef.set(null)
        }
        _isConnected.value = false
    }

    fun getRecentNotifications(): List<String> = synchronized(recentNotifications) {
        recentNotifications.toList().reversed()
    }

    fun clearRecentNotifications() = synchronized(recentNotifications) {
        recentNotifications.clear()
    }

    fun captureScreenSnapshot(): ScreenSnapshot {
        val root = rootInActiveWindow
        val (width, height) = getScreenDimensions()
        val elements = mutableListOf<UiElement>()
        val pkgName = root?.packageName?.toString().orEmpty()

        if (root != null) {
            try {
                traverseNode(root, elements, maxNodes = 250)
            } finally {
                @Suppress("DEPRECATION")
                root.recycle()
            }
        }

        return ScreenSnapshot(
            timestampMs = System.currentTimeMillis(),
            packageName = pkgName,
            windowTitle = currentWindowTitle,
            elements = elements,
            screenWidth = width,
            screenHeight = height
        )
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo,
        out: MutableList<UiElement>,
        maxNodes: Int
    ) {
        if (out.size >= maxNodes) return
        if (!node.isVisibleToUser) return

        val rect = Rect()
        node.getBoundsInScreen(rect)
        val isPassword = node.isPassword
        val text = if (isPassword) "" else node.text?.toString().orEmpty()
        val desc = if (isPassword) "" else node.contentDescription?.toString().orEmpty()
        val viewId = node.viewIdResourceName.orEmpty()
        val className = node.className?.toString().orEmpty()
        val pkgName = node.packageName?.toString().orEmpty()

        val bounds = ElementBounds(rect.left, rect.top, rect.right, rect.bottom)
        if (bounds.isValid && (text.isNotBlank() || desc.isNotBlank() || node.isClickable || node.isEditable || node.isScrollable || node.isFocusable)) {
            out.add(
                UiElement(
                    index = out.size,
                    text = text,
                    contentDescription = desc,
                    viewId = viewId,
                    className = className,
                    packageName = pkgName,
                    bounds = bounds,
                    isClickable = node.isClickable,
                    isLongClickable = node.isLongClickable,
                    isScrollable = node.isScrollable,
                    isEditable = node.isEditable,
                    isFocusable = node.isFocusable,
                    isFocused = node.isFocused,
                    isPassword = isPassword,
                    isChecked = node.isChecked,
                    isEnabled = node.isEnabled
                )
            )
        }

        for (i in 0 until node.childCount) {
            if (out.size >= maxNodes) break
            val child = node.getChild(i) ?: continue
            try {
                traverseNode(child, out, maxNodes)
            } finally {
                @Suppress("DEPRECATION")
                child.recycle()
            }
        }
    }

    fun performGlobalBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun performGlobalHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun performGlobalRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    fun performClickOnElement(element: UiElement): Boolean {
        val node = findNodeMatchingBounds(element.bounds) ?: return false
        return try {
            var current: AccessibilityNodeInfo? = node
            var clicked = false
            var depth = 0
            while (current != null && depth < 5) {
                if (current.isClickable) {
                    clicked = current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    if (clicked) break
                }
                val parent = current.parent
                if (current !== node) {
                    @Suppress("DEPRECATION")
                    current.recycle()
                }
                current = parent
                depth++
            }
            if (current != null && current !== node) {
                @Suppress("DEPRECATION")
                current.recycle()
            }
            clicked
        } finally {
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }

    fun performLongPressOnElement(element: UiElement): Boolean {
        val node = findNodeMatchingBounds(element.bounds) ?: return false
        return try {
            if (node.isLongClickable) {
                node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
            } else {
                false
            }
        } finally {
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }

    fun performSetTextOnFocusedOrFirstEditable(text: String, allowPasswordField: Boolean = false): Pair<Boolean, String> {
        val targetNode = findFocusedOrFirstEditableNode()
            ?: return false to "No editable text field found on this screen."
        return try {
            if (targetNode.isPassword && !allowPasswordField) {
                return false to "Blocked: Maxx does not automatically enter text into password fields for your security."
            }
            targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            val ok = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (ok) true to "Typed text." else false to "Could not set text in the active field."
        } finally {
            @Suppress("DEPRECATION")
            targetNode.recycle()
        }
    }

    fun performClearFocusedEditable(): Pair<Boolean, String> {
        return performSetTextOnFocusedOrFirstEditable("", allowPasswordField = false)
    }

    fun performImeEnterOrAction(): Boolean {
        val targetNode = findFocusedOrFirstEditableNode() ?: return false
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                targetNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            } else {
                false
            }
        } finally {
            @Suppress("DEPRECATION")
            targetNode.recycle()
        }
    }

    fun performCopyOrPaste(actionId: Int): Boolean {
        val targetNode = findFocusedOrFirstEditableNode() ?: return false
        return try {
            if (targetNode.isPassword && actionId == AccessibilityNodeInfo.ACTION_PASTE) {
                return false
            }
            targetNode.performAction(actionId)
        } finally {
            @Suppress("DEPRECATION")
            targetNode.recycle()
        }
    }

    fun performScrollAction(direction: Direction): Boolean {
        val root = rootInActiveWindow ?: return false
        return try {
            val scrollable = findFirstScrollableNode(root) ?: return false
            try {
                val action = when (direction) {
                    Direction.DOWN, Direction.BOTTOM, Direction.RIGHT -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                    Direction.UP, Direction.TOP, Direction.LEFT -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                }
                scrollable.performAction(action)
            } finally {
                if (scrollable !== root) {
                    @Suppress("DEPRECATION")
                    scrollable.recycle()
                }
            }
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }
    }

    suspend fun dispatchTapGesture(x: Float, y: Float, durationMs: Long = 80L): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        return dispatchSingleGesture(GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun dispatchDoubleTapGesture(x: Float, y: Float): Boolean {
        val firstOk = dispatchTapGesture(x, y, 60L)
        if (!firstOk) return false
        kotlinx.coroutines.delay(90L)
        return dispatchTapGesture(x, y, 60L)
    }

    suspend fun dispatchLongPressGesture(x: Float, y: Float, durationMs: Long = 650L): Boolean {
        return dispatchTapGesture(x, y, durationMs)
    }

    suspend fun dispatchSwipeGesture(direction: Direction, durationMs: Long = 320L): Boolean {
        val (w, h) = getScreenDimensions()
        val cx = w * 0.5f
        val cy = h * 0.5f
        val (startX, startY, endX, endY) = when (direction) {
            Direction.LEFT -> Quad(w * 0.82f, cy, w * 0.18f, cy)
            Direction.RIGHT -> Quad(w * 0.18f, cy, w * 0.82f, cy)
            Direction.UP -> Quad(cx, h * 0.72f, cx, h * 0.28f)
            Direction.DOWN -> Quad(cx, h * 0.28f, cx, h * 0.72f)
            Direction.TOP -> Quad(cx, h * 0.25f, cx, h * 0.85f)
            Direction.BOTTOM -> Quad(cx, h * 0.80f, cx, h * 0.20f)
        }
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        return dispatchSingleGesture(GestureDescription.Builder().addStroke(stroke).build())
    }

    private suspend fun dispatchSingleGesture(gesture: GestureDescription): Boolean {
        return withTimeoutOrNull(3_000L) {
            suspendCancellableCoroutine { cont ->
                val dispatched = dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                    null
                )
                if (!dispatched && cont.isActive) {
                    cont.resume(false)
                }
            }
        } ?: false
    }

    private fun findFocusedOrFirstEditableNode(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) {
            @Suppress("DEPRECATION")
            root.recycle()
            return focused
        }
        @Suppress("DEPRECATION")
        focused?.recycle()
        val editable = findFirstEditableNode(root)
        if (editable !== root) {
            @Suppress("DEPRECATION")
            root.recycle()
        }
        return editable
    }

    private fun findFirstEditableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isVisibleToUser && node.isEditable && node.isEnabled) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFirstEditableNode(child)
            if (found != null) {
                if (found !== child) {
                    @Suppress("DEPRECATION")
                    child.recycle()
                }
                return found
            }
            @Suppress("DEPRECATION")
            child.recycle()
        }
        return null
    }

    private fun findFirstScrollableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isVisibleToUser && node.isScrollable && node.isEnabled) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFirstScrollableNode(child)
            if (found != null) {
                if (found !== child) {
                    @Suppress("DEPRECATION")
                    child.recycle()
                }
                return found
            }
            @Suppress("DEPRECATION")
            child.recycle()
        }
        return null
    }

    private fun findNodeMatchingBounds(targetBounds: ElementBounds): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val found = searchNodeByBounds(root, targetBounds)
        if (found !== root) {
            @Suppress("DEPRECATION")
            root.recycle()
        }
        return found
    }

    private fun searchNodeByBounds(
        node: AccessibilityNodeInfo,
        target: ElementBounds
    ): AccessibilityNodeInfo? {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.left == target.left && rect.top == target.top &&
            rect.right == target.right && rect.bottom == target.bottom
        ) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val match = searchNodeByBounds(child, target)
            if (match != null) {
                if (match !== child) {
                    @Suppress("DEPRECATION")
                    child.recycle()
                }
                return match
            }
            @Suppress("DEPRECATION")
            child.recycle()
        }
        return null
    }

    private fun getScreenDimensions(): Pair<Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
    }

    private data class Quad(val x1: Float, val y1: Float, val x2: Float, val y2: Float)

    companion object {
        private const val MAX_NOTIFICATIONS = 15
        private val instanceRef = AtomicReference<MaxxAccessibilityService?>(null)
        private val _isConnected = MutableStateFlow(false)

        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
        val instance: MaxxAccessibilityService?
            get() = instanceRef.get()
    }
}
