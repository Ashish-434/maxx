/* Shared data models for actions, UI elements, and API settings */
package com.maxx.voice

import com.maxx.voice.core.*
import com.maxx.voice.ui.*

enum class ActionType(val wireName: String) {
    CLICK("click"),
    DOUBLE_CLICK("double_click"),
    LONG_PRESS("long_press"),
    SWIPE("swipe"),
    SCROLL("scroll"),
    BACK("back"),
    HOME("home"),
    RECENTS("recents"),
    TYPE_TEXT("type_text"),
    PRESS_ENTER("press_enter"),
    CLEAR_TEXT("clear_text"),
    NEXT_ELEMENT("next_element"),
    PREVIOUS_ELEMENT("previous_element"),
    READ_SCREEN("read_screen"),
    DESCRIBE_SCREEN("describe_screen"),
    IDENTIFY_ELEMENTS("identify_elements"),
    FIND_TEXT("find_text"),
    READ_NOTIFICATIONS("read_notifications"),
    OPEN_APP("open_app"),
    SWITCH_APP("switch_app"),
    OPEN_SETTINGS("open_settings"),
    HIDE_KEYBOARD("hide_keyboard"),
    NEXT_INPUT("next_input"),
    PREVIOUS_INPUT("previous_input"),
    COPY_TEXT("copy_text"),
    PASTE_TEXT("paste_text"),
    SEARCH_TEXT("search_text"),
    WAIT("wait"),
    STOP("stop"),
    START_LISTENING("start_listening"),
    STOP_LISTENING("stop_listening"),
    CANCEL("cancel"),
    REPEAT_LAST("repeat_last"),
    CONFIRM("confirm"),
    ASK_CLARIFICATION("ask_clarification");

    companion object {
        fun fromWireName(name: String?): ActionType? {
            if (name.isNullOrBlank()) return null
            val normalized = name.trim().lowercase().replace('-', '_').replace(' ', '_')
            return entries.firstOrNull { it.wireName == normalized || it.name.lowercase() == normalized }
        }
    }
}

enum class Direction(val wireName: String) {
    UP("up"),
    DOWN("down"),
    LEFT("left"),
    RIGHT("right"),
    TOP("top"),
    BOTTOM("bottom");

    companion object {
        fun fromWireName(value: String?): Direction? {
            if (value.isNullOrBlank()) return null
            return entries.firstOrNull { it.wireName == value.trim().lowercase() }
        }
    }
}

enum class ElementCategory(val wireName: String) {
    BUTTONS("buttons"),
    TEXT_FIELDS("text_fields"),
    CLICKABLE("clickable"),
    SCROLLABLE("scrollable"),
    ALL("all");

    companion object {
        fun fromWireName(value: String?): ElementCategory {
            if (value.isNullOrBlank()) return ALL
            return entries.firstOrNull { it.wireName == value.trim().lowercase() } ?: ALL
        }
    }
}

enum class SafetyRisk {
    SAFE,
    NEEDS_CONFIRMATION,
    BLOCKED
}

data class ActionCommand(
    val action: ActionType,
    val target: String? = null,
    val direction: Direction? = null,
    val text: String? = null,
    val appName: String? = null,
    val settingsSection: String? = null,
    val elementCategory: ElementCategory = ElementCategory.ALL,
    val durationMs: Long? = null,
    val pages: Int = 1,
    val message: String? = null,
    val targetIndex: Int? = null,
    val rawUtterance: String = "",
    val source: CommandSource = CommandSource.LOCAL
)

enum class CommandSource {
    LOCAL,
    AI_TEXT,
    AI_VISION,
    DISAMBIGUATION,
    CONFIRMATION
}

data class ActionResult(
    val success: Boolean,
    val spokenFeedback: String,
    val detail: String = spokenFeedback,
    val needsClarification: Boolean = false,
    val clarificationOptions: List<UiElement> = emptyList(),
    val needsConfirmation: Boolean = false,
    val pendingCommand: ActionCommand? = null,
    val confirmationReason: String? = null
)

data class PendingConfirmation(
    val command: ActionCommand,
    val prompt: String,
    val reason: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class PendingDisambiguation(
    val originalCommand: ActionCommand,
    val candidates: List<UiElement>,
    val prompt: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class ElementBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Float get() = left + width / 2f
    val centerY: Float get() = top + height / 2f
    val isValid: Boolean get() = width > 0 && height > 0 && right > 0 && bottom > 0
}

data class UiElement(
    val index: Int,
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val className: String,
    val packageName: String,
    val bounds: ElementBounds,
    val isClickable: Boolean,
    val isLongClickable: Boolean,
    val isScrollable: Boolean,
    val isEditable: Boolean,
    val isFocusable: Boolean,
    val isFocused: Boolean,
    val isPassword: Boolean,
    val isChecked: Boolean = false,
    val isEnabled: Boolean = true
) {
    val displayLabel: String
        get() = when {
            isPassword -> "Password field"
            text.isNotBlank() -> text.trim()
            contentDescription.isNotBlank() -> contentDescription.trim()
            viewId.isNotBlank() -> viewId.substringAfterLast('/').replace('_', ' ').trim()
            else -> className.substringAfterLast('.')
        }

    val isButtonLike: Boolean
        get() {
            val simple = className.substringAfterLast('.').lowercase()
            return isClickable && (
                simple.contains("button") ||
                    simple.contains("tab") ||
                    simple.contains("chip") ||
                    simple.contains("switch") ||
                    simple.contains("checkbox") ||
                    contentDescription.isNotBlank() ||
                    text.isNotBlank()
                )
        }
}

data class ScreenSnapshot(
    val timestampMs: Long,
    val packageName: String,
    val windowTitle: String,
    val elements: List<UiElement>,
    val screenWidth: Int,
    val screenHeight: Int
) {
    val clickableElements: List<UiElement>
        get() = elements.filter { it.isClickable && it.bounds.isValid && it.isEnabled }

    val editableElements: List<UiElement>
        get() = elements.filter { it.isEditable && it.bounds.isValid && it.isEnabled }

    val scrollableElements: List<UiElement>
        get() = elements.filter { it.isScrollable && it.bounds.isValid && it.isEnabled }

    val visibleTexts: List<String>
        get() = elements
            .filter { !it.isPassword }
            .mapNotNull { el ->
                val label = el.text.ifBlank { el.contentDescription }.trim()
                label.takeIf { it.isNotBlank() }
            }
            .distinct()

    fun hasSufficientAccessibilityInfo(): Boolean {
        val meaningful = elements.count {
            !it.isPassword && (it.text.isNotBlank() || it.contentDescription.isNotBlank() || it.isClickable)
        }
        return meaningful >= 2
    }

    fun toCompactPromptSummary(maxElements: Int = 60): String {
        val sb = StringBuilder()
        sb.appendLine("Package: ${packageName.ifBlank { "unknown" }}")
        if (windowTitle.isNotBlank()) sb.appendLine("Window: $windowTitle")
        sb.appendLine("Elements (index | role | label | flags):")
        elements
            .filter { it.bounds.isValid && (it.text.isNotBlank() || it.contentDescription.isNotBlank() || it.isClickable || it.isEditable || it.isScrollable) }
            .take(maxElements)
            .forEach { el ->
                val role = el.className.substringAfterLast('.')
                val flags = buildList {
                    if (el.isClickable) add("clickable")
                    if (el.isLongClickable) add("long_clickable")
                    if (el.isEditable) add("editable")
                    if (el.isScrollable) add("scrollable")
                    if (el.isFocused) add("focused")
                    if (el.isPassword) add("password_protected")
                }.joinToString(",")
                val safeLabel = if (el.isPassword) "[PASSWORD_FIELD]" else el.displayLabel.take(80)
                sb.appendLine("${el.index} | $role | \"$safeLabel\" | [$flags]")
            }
        return sb.toString()
    }
}

sealed class TargetMatchResult {
    data class UniqueMatch(val element: UiElement, val confidence: Float) : TargetMatchResult()
    data class AmbiguousMatch(val candidates: List<UiElement>) : TargetMatchResult()
    data class NoMatch(val reason: String) : TargetMatchResult()
}

enum class AiProvider(
    val displayName: String,
    val defaultUrl: String,
    val defaultModel: String,
    val wireFormat: ProviderWireFormat
) {
    OPENAI(
        displayName = "OpenAI",
        defaultUrl = "https://api.openai.com/v1/chat/completions",
        defaultModel = "gpt-4o-mini",
        wireFormat = ProviderWireFormat.OPENAI_COMPATIBLE
    ),
    GEMINI(
        displayName = "Google Gemini",
        defaultUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModel = "gemini-2.0-flash",
        wireFormat = ProviderWireFormat.GEMINI
    ),
    OPENROUTER(
        displayName = "OpenRouter",
        defaultUrl = "https://openrouter.ai/api/v1/chat/completions",
        defaultModel = "openai/gpt-4o-mini",
        wireFormat = ProviderWireFormat.OPENAI_COMPATIBLE
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        defaultUrl = "https://api.deepseek.com/v1/chat/completions",
        defaultModel = "deepseek-chat",
        wireFormat = ProviderWireFormat.OPENAI_COMPATIBLE
    ),
    CUSTOM(
        displayName = "Custom (OpenAI-compatible)",
        defaultUrl = "https://api.openai.com/v1/chat/completions",
        defaultModel = "gpt-4o-mini",
        wireFormat = ProviderWireFormat.OPENAI_COMPATIBLE
    );

    companion object {
        fun fromName(name: String?): AiProvider {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: OPENAI
        }
    }
}

enum class ProviderWireFormat {
    OPENAI_COMPATIBLE,
    GEMINI
}

data class ApiConfig(
    val provider: AiProvider = AiProvider.OPENAI,
    val apiUrl: String = AiProvider.OPENAI.defaultUrl,
    val apiKey: String = "",
    val model: String = AiProvider.OPENAI.defaultModel,
    val visionFallbackEnabled: Boolean = false
) {
    val isConfigured: Boolean
        get() = apiUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()
}
