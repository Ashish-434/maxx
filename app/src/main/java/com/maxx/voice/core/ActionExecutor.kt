/* Executes parsed voice actions on Android */
package com.maxx.voice.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import com.maxx.voice.*
import com.maxx.voice.ui.*
import kotlinx.coroutines.delay

/**
 * Structured action execution engine.
 * For every action: validates parameters, checks permissions, executes via
 * appropriate Android APIs (AccessibilityService.performAction, dispatchGesture,
 * performGlobalAction, or PackageManager), verifies outcome where possible,
 * and returns clear spoken/UI feedback.
 */
class ActionExecutionEngine(
    private val context: Context,
    private val safetyGuard: SafetyGuard
) {
    private var focusedElementCursor: Int = -1
    private var focusedInputCursor: Int = -1

    suspend fun execute(
        command: ActionCommand,
        bypassConfirmation: Boolean = false,
        explicitTarget: UiElement? = null
    ): ActionResult {
        if (safetyGuard.isEmergencyStopped() && command.action != ActionType.STOP) {
            return ActionResult(false, "Stopped. Emergency stop is active.")
        }

        // Actions that do not require AccessibilityService
        when (command.action) {
            ActionType.OPEN_APP, ActionType.SWITCH_APP -> return executeOpenApp(command.appName)
            ActionType.OPEN_SETTINGS -> return executeOpenSettings(command.settingsSection)
            ActionType.WAIT -> {
                val ms = (command.durationMs ?: 1000L).coerceIn(200L, 10_000L)
                delay(ms)
                return ActionResult(true, "Waited ${ms / 1000.0} seconds.")
            }
            ActionType.STOP -> {
                safetyGuard.triggerEmergencyStop()
                return ActionResult(true, "Stopped all actions.")
            }
            ActionType.ASK_CLARIFICATION -> {
                val msg = command.message ?: "Could you clarify what you want me to do?"
                return ActionResult(false, msg, needsClarification = true)
            }
            else -> Unit
        }

        // All remaining actions require MaxxAccessibilityService to be enabled
        val service = MaxxAccessibilityService.instance
            ?: return ActionResult(
                success = false,
                spokenFeedback = "Accessibility service is off. Please enable Maxx Voice Operator in Permissions.",
                detail = "MaxxAccessibilityService is not connected."
            )

        return when (command.action) {
            ActionType.BACK -> {
                val beforePkg = service.captureScreenSnapshot().packageName
                val ok = service.performGlobalBack()
                if (ok) {
                    delay(200L)
                    val afterPkg = service.captureScreenSnapshot().packageName
                    val note = if (beforePkg != afterPkg && afterPkg.isNotBlank()) " Returned to ${afterPkg.substringAfterLast('.')}." else ""
                    ActionResult(true, "Went back.$note")
                } else {
                    ActionResult(false, "Could not perform Back action on this screen.")
                }
            }

            ActionType.HOME -> {
                val ok = service.performGlobalHome()
                if (ok) ActionResult(true, "Opened Home screen.")
                else ActionResult(false, "Could not navigate to Home screen.")
            }

            ActionType.RECENTS -> {
                val ok = service.performGlobalRecents()
                if (ok) ActionResult(true, "Opened Recent apps.")
                else ActionResult(false, "Could not open Recent apps.")
            }

            ActionType.SCROLL -> executeScroll(service, command.direction ?: Direction.DOWN)

            ActionType.SWIPE -> executeSwipe(service, command.direction ?: Direction.LEFT)

            ActionType.CLICK, ActionType.DOUBLE_CLICK, ActionType.LONG_PRESS -> {
                executeTargetedTouch(service, command, bypassConfirmation, explicitTarget)
            }

            ActionType.NEXT_ELEMENT -> executeCycleElement(service, forward = true)
            ActionType.PREVIOUS_ELEMENT -> executeCycleElement(service, forward = false)

            ActionType.NEXT_INPUT -> executeCycleInput(service, forward = true)
            ActionType.PREVIOUS_INPUT -> executeCycleInput(service, forward = false)

            ActionType.TYPE_TEXT -> executeTypeText(service, command.text, submit = false)
            ActionType.SEARCH_TEXT -> executeTypeText(service, command.text, submit = true)

            ActionType.CLEAR_TEXT -> {
                val (ok, msg) = service.performClearFocusedEditable()
                ActionResult(ok, if (ok) "Cleared the text field." else msg)
            }

            ActionType.PRESS_ENTER -> {
                if (!bypassConfirmation) {
                    val safety = safetyGuard.evaluate(command)
                    if (safety.risk == SafetyRisk.NEEDS_CONFIRMATION) {
                        return ActionResult(
                            success = false,
                            spokenFeedback = safety.reason ?: "Please confirm before submitting.",
                            needsConfirmation = true,
                            pendingCommand = command,
                            confirmationReason = safety.reason
                        )
                    }
                }
                val ok = service.performImeEnterOrAction()
                if (ok) {
                    ActionResult(true, "Pressed Enter.")
                } else {
                    // Fallback: look for a visible Search/Go/Done/Send button without guessing coordinates
                    val snapshot = service.captureScreenSnapshot()
                    val submitBtn = snapshot.clickableElements.firstOrNull { el ->
                        val lbl = el.displayLabel.lowercase()
                        lbl in setOf("search", "go", "done", "next", "submit")
                    }
                    if (submitBtn != null && service.performClickOnElement(submitBtn)) {
                        ActionResult(true, "Tapped ${submitBtn.displayLabel}.")
                    } else {
                        ActionResult(false, "Could not press Enter on this field.")
                    }
                }
            }

            ActionType.HIDE_KEYBOARD -> {
                val ok = service.performGlobalBack()
                ActionResult(ok, if (ok) "Hid keyboard." else "Could not hide keyboard.")
            }

            ActionType.COPY_TEXT -> {
                val ok = service.performCopyOrPaste(AccessibilityNodeInfo.ACTION_COPY)
                ActionResult(ok, if (ok) "Copied selected text." else "Could not copy text on this screen.")
            }

            ActionType.PASTE_TEXT -> {
                val ok = service.performCopyOrPaste(AccessibilityNodeInfo.ACTION_PASTE)
                ActionResult(ok, if (ok) "Pasted clipboard text." else "Could not paste here (field may be protected or not editable).")
            }

            ActionType.READ_SCREEN -> {
                val snapshot = service.captureScreenSnapshot()
                val speech = ScreenRecognitionEngine.summarizeScreenForSpeech(snapshot)
                ActionResult(true, speech)
            }

            ActionType.DESCRIBE_SCREEN -> {
                val snapshot = service.captureScreenSnapshot()
                val speech = ScreenRecognitionEngine.describeScreenForSpeech(snapshot)
                ActionResult(true, speech)
            }

            ActionType.IDENTIFY_ELEMENTS -> {
                val snapshot = service.captureScreenSnapshot()
                executeIdentifyElements(snapshot, command.elementCategory)
            }

            ActionType.FIND_TEXT -> {
                val needle = (command.text ?: command.target).orEmpty().trim()
                if (needle.isBlank()) {
                    ActionResult(false, "Please tell me what text to find.")
                } else {
                    val snapshot = service.captureScreenSnapshot()
                    val matches = snapshot.elements.filter { el ->
                        !el.isPassword && (
                            el.text.contains(needle, ignoreCase = true) ||
                                el.contentDescription.contains(needle, ignoreCase = true)
                            )
                    }
                    if (matches.isEmpty()) {
                        ActionResult(false, "I did not find '$needle' on the current screen.")
                    } else {
                        val labels = matches.map { it.displayLabel }.distinct().take(4).joinToString(", ")
                        ActionResult(true, "Found ${matches.size} match${if (matches.size == 1) "" else "es"} for $needle: $labels.")
                    }
                }
            }

            ActionType.READ_NOTIFICATIONS -> {
                val items = service.getRecentNotifications()
                if (items.isEmpty()) {
                    ActionResult(true, "No recent accessible notifications captured.")
                } else {
                    val summary = items.take(5).joinToString(". ")
                    ActionResult(true, "Recent notifications: $summary.")
                }
            }

            else -> ActionResult(false, "Unsupported action: ${command.action.wireName}.")
        }
    }

    private suspend fun executeTargetedTouch(
        service: MaxxAccessibilityService,
        command: ActionCommand,
        bypassConfirmation: Boolean,
        explicitTarget: UiElement?
    ): ActionResult {
        val snapshot = service.captureScreenSnapshot()
        val resolvedElement: UiElement = explicitTarget ?: run {
            if (command.targetIndex != null) {
                snapshot.elements.firstOrNull { it.index == command.targetIndex }
                    ?: return ActionResult(false, "Element index ${command.targetIndex} is no longer on screen.")
            } else {
                val targetName = command.target?.trim().orEmpty()
                if (targetName.isBlank()) {
                    return ActionResult(false, "Please specify which button or element to tap.")
                }
                when (val match = ScreenRecognitionEngine.findTarget(snapshot, targetName)) {
                    is TargetMatchResult.UniqueMatch -> match.element
                    is TargetMatchResult.AmbiguousMatch -> {
                        val optionText = match.candidates
                            .mapIndexed { idx, el -> "${idx + 1}: ${el.displayLabel}" }
                            .joinToString(", ")
                        return ActionResult(
                            success = false,
                            spokenFeedback = "I found multiple matching elements: $optionText. Which one should I choose?",
                            needsClarification = true,
                            clarificationOptions = match.candidates
                        )
                    }
                    is TargetMatchResult.NoMatch -> {
                        return ActionResult(false, match.reason)
                    }
                }
            }
        }

        // Safety gate before executing tap/long press/double click
        if (!bypassConfirmation) {
            val safety = safetyGuard.evaluate(command, resolvedElement)
            if (safety.risk == SafetyRisk.BLOCKED) {
                return ActionResult(false, safety.reason ?: "Action blocked by safety guard.")
            }
            if (safety.risk == SafetyRisk.NEEDS_CONFIRMATION) {
                return ActionResult(
                    success = false,
                    spokenFeedback = "${safety.reason} Target is '${resolvedElement.displayLabel}'.",
                    needsConfirmation = true,
                    pendingCommand = command.copy(target = resolvedElement.displayLabel, targetIndex = resolvedElement.index),
                    confirmationReason = safety.reason
                )
            }
        }

        if (!resolvedElement.bounds.isValid) {
            return ActionResult(false, "Target '${resolvedElement.displayLabel}' does not have valid screen bounds.")
        }

        val cx = resolvedElement.bounds.centerX
        val cy = resolvedElement.bounds.centerY
        val executed = when (command.action) {
            ActionType.CLICK -> {
                service.performClickOnElement(resolvedElement) || service.dispatchTapGesture(cx, cy)
            }
            ActionType.DOUBLE_CLICK -> {
                service.dispatchDoubleTapGesture(cx, cy)
            }
            ActionType.LONG_PRESS -> {
                service.performLongPressOnElement(resolvedElement) || service.dispatchLongPressGesture(cx, cy)
            }
            else -> false
        }

        val verb = when (command.action) {
            ActionType.DOUBLE_CLICK -> "Double tapped"
            ActionType.LONG_PRESS -> "Long pressed"
            else -> "Tapped"
        }

        return if (executed) {
            ActionResult(true, "$verb ${resolvedElement.displayLabel}.")
        } else {
            ActionResult(false, "Could not interact with ${resolvedElement.displayLabel}. The app may restrict accessibility gestures.")
        }
    }

    private suspend fun executeScroll(
        service: MaxxAccessibilityService,
        direction: Direction
    ): ActionResult {
        val repeats = when (direction) {
            Direction.TOP, Direction.BOTTOM -> 4
            else -> 1
        }
        var anySuccess = false
        for (i in 0 until repeats) {
            if (safetyGuard.isEmergencyStopped()) break
            val nodeScrolled = service.performScrollAction(direction)
            val gestureScrolled = if (!nodeScrolled) {
                // Swipe gesture direction is opposite to scroll content direction
                val swipeDir = when (direction) {
                    Direction.DOWN, Direction.BOTTOM -> Direction.UP
                    Direction.UP, Direction.TOP -> Direction.DOWN
                    Direction.LEFT -> Direction.RIGHT
                    Direction.RIGHT -> Direction.LEFT
                }
                service.dispatchSwipeGesture(swipeDir, durationMs = 340L)
            } else {
                true
            }
            if (gestureScrolled) anySuccess = true else break
            if (repeats > 1) delay(180L)
        }

        return if (anySuccess) {
            ActionResult(true, "Scrolled ${direction.wireName}.")
        } else {
            ActionResult(false, "Could not scroll ${direction.wireName} on this screen.")
        }
    }

    private suspend fun executeSwipe(
        service: MaxxAccessibilityService,
        direction: Direction
    ): ActionResult {
        val ok = service.dispatchSwipeGesture(direction)
        return if (ok) {
            ActionResult(true, "Swiped ${direction.wireName}.")
        } else {
            ActionResult(false, "Could not swipe ${direction.wireName} on this screen.")
        }
    }

    private suspend fun executeCycleElement(
        service: MaxxAccessibilityService,
        forward: Boolean
    ): ActionResult {
        val clickables = service.captureScreenSnapshot().clickableElements
        if (clickables.isEmpty()) {
            return ActionResult(false, "No clickable elements found on this screen.")
        }
        focusedElementCursor = if (forward) {
            (focusedElementCursor + 1).mod(clickables.size)
        } else {
            if (focusedElementCursor <= 0) clickables.lastIndex else focusedElementCursor - 1
        }
        val target = clickables[focusedElementCursor]
        val ok = service.performClickOnElement(target) ||
            service.dispatchTapGesture(target.bounds.centerX, target.bounds.centerY)
        return if (ok) {
            ActionResult(true, "Selected ${target.displayLabel} (${focusedElementCursor + 1} of ${clickables.size}).")
        } else {
            ActionResult(false, "Could not select ${target.displayLabel}.")
        }
    }

    private suspend fun executeCycleInput(
        service: MaxxAccessibilityService,
        forward: Boolean
    ): ActionResult {
        val inputs = service.captureScreenSnapshot().editableElements.filter { !it.isPassword }
        if (inputs.isEmpty()) {
            return ActionResult(false, "No editable text fields found on this screen.")
        }
        focusedInputCursor = if (forward) {
            (focusedInputCursor + 1).mod(inputs.size)
        } else {
            if (focusedInputCursor <= 0) inputs.lastIndex else focusedInputCursor - 1
        }
        val target = inputs[focusedInputCursor]
        val ok = service.performClickOnElement(target) ||
            service.dispatchTapGesture(target.bounds.centerX, target.bounds.centerY)
        return if (ok) {
            ActionResult(true, "Moved to input field ${target.displayLabel}.")
        } else {
            ActionResult(false, "Could not focus input field ${target.displayLabel}.")
        }
    }

    private suspend fun executeTypeText(
        service: MaxxAccessibilityService,
        text: String?,
        submit: Boolean
    ): ActionResult {
        val value = text?.trim().orEmpty()
        if (value.isBlank()) {
            return ActionResult(false, "No text was provided to type.")
        }
        val (ok, msg) = service.performSetTextOnFocusedOrFirstEditable(value, allowPasswordField = false)
        if (!ok) return ActionResult(false, msg)
        if (submit) {
            delay(180L)
            service.performImeEnterOrAction()
            return ActionResult(true, "Searched for $value.")
        }
        return ActionResult(true, "Typed $value.")
    }

    private fun executeIdentifyElements(
        snapshot: ScreenSnapshot,
        category: ElementCategory
    ): ActionResult {
        val list = when (category) {
            ElementCategory.BUTTONS -> snapshot.clickableElements.filter { it.isButtonLike }
            ElementCategory.TEXT_FIELDS -> snapshot.editableElements
            ElementCategory.CLICKABLE -> snapshot.clickableElements
            ElementCategory.SCROLLABLE -> snapshot.scrollableElements
            ElementCategory.ALL -> snapshot.clickableElements + snapshot.editableElements
        }
        if (list.isEmpty()) {
            return ActionResult(true, "No ${category.wireName.replace('_', ' ')} found on this screen.")
        }
        val labels = list.map { it.displayLabel }.distinct().take(8)
        return ActionResult(
            true,
            "Found ${list.size} ${category.wireName.replace('_', ' ')}: ${labels.joinToString(", ")}."
        )
    }

    private fun executeOpenApp(rawAppName: String?): ActionResult {
        val query = rawAppName?.trim().orEmpty()
        if (query.isBlank()) {
            return ActionResult(false, "Please tell me which app to open.")
        }

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val launchables = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)

        val normalizedQuery = query.lowercase()
        val exact = launchables.firstOrNull { info ->
            info.loadLabel(pm).toString().equals(query, ignoreCase = true)
        }
        val partial = exact ?: launchables.firstOrNull { info ->
            val label = info.loadLabel(pm).toString().lowercase()
            label.contains(normalizedQuery) || normalizedQuery.contains(label)
        }

        if (partial == null) {
            return ActionResult(false, "I could not find an installed app named $query.")
        }

        val pkg = partial.activityInfo.packageName
        val label = partial.loadLabel(pm).toString()
        val launchIntent = pm.getLaunchIntentForPackage(pkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return ActionResult(false, "App $label cannot be launched directly.")

        return try {
            context.startActivity(launchIntent)
            ActionResult(true, "Opening $label.")
        } catch (e: Exception) {
            ActionResult(false, "Failed to open $label: ${e.message}")
        }
    }

    private fun executeOpenSettings(section: String?): ActionResult {
        val action = when (section?.lowercase()) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return try {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            val label = section?.takeIf { it != "main" } ?: "Android"
            ActionResult(true, "Opened $label settings.")
        } catch (e: Exception) {
            ActionResult(false, "Could not open settings: ${e.message}")
        }
    }
}
