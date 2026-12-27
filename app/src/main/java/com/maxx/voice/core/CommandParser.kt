/* Hindi, English, and Hinglish command parser + JSON validator */
package com.maxx.voice.core

import com.maxx.voice.*
import com.maxx.voice.ui.*
import java.text.Normalizer
import org.json.JSONObject

/**
 * Normalizes Hindi (Devanagari), Hinglish, and English voice transcripts into
 * a clean lowercase form while preserving original text for dictation/typing.
 * Adapted from Maxx's hinglish.js and maxx-commands.js conventions.
 */
object HinglishNormalizer {

    private val wakePrefixRegex = Regex(
        """^(?:(?:hey|hi|hello|okay|ok|sun|suno|अरे|हे|ओके|सुनो)\s+)?(?:maxx|jeeva|jiva|जीवा|जिवा)[\s,.:!?।-]+""",
        RegexOption.IGNORE_CASE
    )

    private val devanagariWordMap = mapOf(
        "पीछे" to "peeche",
        "वापस" to "wapas",
        "जाओ" to "jao",
        "जाइए" to "jao",
        "होम" to "home",
        "घर" to "home",
        "रीसेंट" to "recents",
        "रिसेंट" to "recents",
        "नीचे" to "neeche",
        "ऊपर" to "upar",
        "स्क्रॉल" to "scroll",
        "स्वाइप" to "swipe",
        "बाएं" to "left",
        "बाएँ" to "left",
        "बायें" to "left",
        "दाएं" to "right",
        "दाएँ" to "right",
        "दायें" to "right",
        "क्लिक" to "click",
        "दबाओ" to "dabao",
        "दबा" to "dabao",
        "दबाइए" to "dabao",
        "टैप" to "tap",
        "डबल" to "double",
        "लॉन्ग" to "long",
        "प्रेस" to "press",
        "खोलो" to "kholo",
        "खोल" to "kholo",
        "खोलिए" to "kholo",
        "बंद" to "band",
        "करो" to "karo",
        "कर" to "karo",
        "दो" to "do",
        "लिखो" to "likho",
        "टाइप" to "type",
        "सर्च" to "search",
        "खोजो" to "search",
        "खोजें" to "search",
        "ढूंढो" to "find",
        "ढूँढो" to "find",
        "साफ" to "clear",
        "साफ़" to "clear",
        "मिटाओ" to "clear",
        "हटाओ" to "clear",
        "एंटर" to "enter",
        "कीबोर्ड" to "keyboard",
        "छुपाओ" to "hide",
        "कॉपी" to "copy",
        "पेस्ट" to "paste",
        "स्क्रीन" to "screen",
        "पढ़ो" to "padho",
        "पढो" to "padho",
        "बताओ" to "batao",
        "बटन" to "button",
        "नोटिफिकेशन" to "notifications",
        "सेटिंग्स" to "settings",
        "सेटिंग" to "settings",
        "अगला" to "next",
        "पिछला" to "previous",
        "पेज" to "page",
        "सबसे" to "sabse",
        "थोड़ा" to "thoda",
        "थोडा" to "thoda",
        "एक" to "ek",
        "स्टेप" to "step",
        "रुको" to "stop",
        "रुक" to "stop",
        "स्टॉप" to "stop",
        "कैंसल" to "cancel",
        "रद्द" to "cancel",
        "दोहराओ" to "repeat",
        "फिर" to "phir",
        "से" to "se",
        "हाँ" to "haan",
        "हां" to "haan",
        "जी" to "ji",
        "नहीं" to "nahi",
        "नही" to "nahi",
        "कन्फर्म" to "confirm",
        "सुनना" to "listening",
        "सुनो" to "listen",
        "शुरू" to "start",
        "यूट्यूब" to "youtube",
        "व्हाट्सएप" to "whatsapp",
        "क्रोम" to "chrome",
        "गूगल" to "google",
        "कैमरा" to "camera",
        "कैलकुलेटर" to "calculator",
        "मैप्स" to "maps",
        "जीमेल" to "gmail",
        "पहला" to "1",
        "दूसरा" to "2",
        "तीसरा" to "3",
        "चौथा" to "4"
    )

    fun stripWakeWord(raw: String): String {
        val nfc = Normalizer.normalize(raw.trim(), Normalizer.Form.NFC)
        return nfc.replace(wakePrefixRegex, "").trim()
    }

    fun normalizeForMatching(raw: String): String {
        val stripped = stripWakeWord(raw)
        if (stripped.isEmpty()) return ""
        val tokens = stripped
            .replace(Regex("[.!?।,]+$"), "")
            .split(Regex("\\s+"))
            .map { token ->
                val cleanToken = token.trim(',', '.', '!', '?', '।', '"', '\'')
                devanagariWordMap[cleanToken] ?: cleanToken.lowercase()
            }
        return tokens.joinToString(" ").replace(Regex("\\s+"), " ").trim()
    }

    fun containsDevanagari(text: String): Boolean {
        return text.any { it in '\u0900'..'\u097F' }
    }
}

/**
 * Deterministic, zero-API-cost voice command parser supporting natural Hindi,
 * English, and Hinglish variations across all core Maxx Android command categories.
 * Returns null when a command is complex or open-ended so Maxx can delegate it to the AI API.
 */
object LocalCommandParser {

    fun parse(rawUtterance: String): ActionCommand? {
        val stripped = HinglishNormalizer.stripWakeWord(rawUtterance)
        val norm = HinglishNormalizer.normalizeForMatching(rawUtterance)
        if (norm.isEmpty()) return null

        // 1. VOICE CONTROL & EMERGENCY STOP (highest priority)
        if (matchesAny(
                norm,
                "stop", "emergency stop", "stop now", "stop execution", "ruko", "ruk jao",
                "band karo", "sab band karo", "abhi ruko", "halt"
            )
        ) {
            return cmd(ActionType.STOP, rawUtterance)
        }

        if (matchesAny(
                norm,
                "stop listening", "sunna band karo", "mic band karo", "listening band karo",
                "mute mic", "pause listening"
            )
        ) {
            return cmd(ActionType.STOP_LISTENING, rawUtterance)
        }

        if (matchesAny(
                norm,
                "start listening", "sunna shuru karo", "mic on karo", "listen", "suno"
            )
        ) {
            return cmd(ActionType.START_LISTENING, rawUtterance)
        }

        if (matchesAny(
                norm,
                "cancel", "cancel command", "cancel karo", "chhodo", "rehne do", "nahi", "no", "abort"
            )
        ) {
            return cmd(ActionType.CANCEL, rawUtterance)
        }

        if (matchesAny(
                norm,
                "confirm", "confirm karo", "yes", "haan", "haa", "ha", "theek hai", "ok confirm",
                "ji haan", "kar do", "proceed"
            )
        ) {
            return cmd(ActionType.CONFIRM, rawUtterance)
        }

        if (matchesAny(
                norm,
                "repeat", "repeat last", "repeat last response", "phir se bolo", "dobara bolo",
                "repeat karo", "kya kaha"
            )
        ) {
            return cmd(ActionType.REPEAT_LAST, rawUtterance)
        }

        // 2. NAVIGATION
        if (matchesAny(
                norm,
                "back", "go back", "peeche jao", "piche jao", "ek step wapas", "wapas jao",
                "wapas", "return", "return to previous screen", "previous screen", "pichli screen",
                "peeche", "piche"
            )
        ) {
            return cmd(ActionType.BACK, rawUtterance)
        }

        if (matchesAny(
                norm,
                "home", "go home", "home screen", "go to home", "return to home screen",
                "home jao", "home par jao", "home pe jao", "home screen par jao"
            )
        ) {
            return cmd(ActionType.HOME, rawUtterance)
        }

        if (matchesAny(
                norm,
                "recents", "recent apps", "open recent apps", "open recent applications",
                "recent apps kholo", "recents kholo", "pichle apps", "app switcher"
            )
        ) {
            return cmd(ActionType.RECENTS, rawUtterance)
        }

        // Scroll to top / bottom
        if (matchesAny(
                norm,
                "scroll to top", "go to top", "top par jao", "sabse upar jao", "sabse upar",
                "upar tak scroll karo", "scroll top"
            )
        ) {
            return ActionCommand(ActionType.SCROLL, direction = Direction.TOP, rawUtterance = rawUtterance)
        }

        if (matchesAny(
                norm,
                "scroll to bottom", "go to bottom", "bottom par jao", "sabse neeche jao",
                "sabse niche jao", "sabse neeche", "neeche tak scroll karo", "scroll bottom"
            )
        ) {
            return ActionCommand(ActionType.SCROLL, direction = Direction.BOTTOM, rawUtterance = rawUtterance)
        }

        // Page up / down & Scroll up / down
        if (matchesAny(
                norm,
                "scroll down", "niche scroll karo", "neeche scroll karo", "thoda neeche jao",
                "thoda niche jao", "neeche jao", "niche jao", "neeche karo", "niche karo",
                "move down", "page down", "scroll down karo", "aage scroll karo"
            )
        ) {
            return ActionCommand(ActionType.SCROLL, direction = Direction.DOWN, rawUtterance = rawUtterance)
        }

        if (matchesAny(
                norm,
                "scroll up", "upar scroll karo", "thoda upar jao", "upar jao", "upar karo",
                "move up", "page up", "scroll up karo", "oopar jao", "oopar scroll karo"
            )
        ) {
            return ActionCommand(ActionType.SCROLL, direction = Direction.UP, rawUtterance = rawUtterance)
        }

        // Next / Previous page
        if (matchesAny(norm, "next page", "agla page", "next page jao", "agle page par jao")) {
            return ActionCommand(ActionType.SWIPE, direction = Direction.LEFT, rawUtterance = rawUtterance)
        }
        if (matchesAny(norm, "previous page", "pichla page", "pichle page par jao", "prev page")) {
            return ActionCommand(ActionType.SWIPE, direction = Direction.RIGHT, rawUtterance = rawUtterance)
        }

        // 3. SWIPE GESTURES
        if (matchesAny(norm, "swipe left", "left swipe", "left swipe karo", "baaye swipe karo")) {
            return ActionCommand(ActionType.SWIPE, direction = Direction.LEFT, rawUtterance = rawUtterance)
        }
        if (matchesAny(norm, "swipe right", "right swipe", "right swipe karo", "daaye swipe karo")) {
            return ActionCommand(ActionType.SWIPE, direction = Direction.RIGHT, rawUtterance = rawUtterance)
        }
        if (matchesAny(norm, "swipe up", "up swipe", "upar swipe karo")) {
            return ActionCommand(ActionType.SWIPE, direction = Direction.UP, rawUtterance = rawUtterance)
        }
        if (matchesAny(norm, "swipe down", "down swipe", "neeche swipe karo", "niche swipe karo")) {
            return ActionCommand(ActionType.SWIPE, direction = Direction.DOWN, rawUtterance = rawUtterance)
        }

        // 4. ELEMENT NAVIGATION
        if (matchesAny(norm, "next element", "click next element", "agla element", "next item")) {
            return cmd(ActionType.NEXT_ELEMENT, rawUtterance)
        }
        if (matchesAny(norm, "previous element", "click previous element", "pichla element", "prev element", "previous item")) {
            return cmd(ActionType.PREVIOUS_ELEMENT, rawUtterance)
        }
        if (matchesAny(norm, "next input", "next input field", "move to next input field", "next field", "agla field")) {
            return cmd(ActionType.NEXT_INPUT, rawUtterance)
        }
        if (matchesAny(norm, "previous input", "previous input field", "move to previous input field", "previous field", "pichla field")) {
            return cmd(ActionType.PREVIOUS_INPUT, rawUtterance)
        }

        // 5. TEXT INPUT ACTIONS
        if (matchesAny(norm, "press enter", "enter", "enter dabao", "enter press karo", "submit")) {
            return cmd(ActionType.PRESS_ENTER, rawUtterance)
        }
        if (matchesAny(norm, "clear text", "clear text field", "clear field", "text clear karo", "text mitao", "sab mitao", "clear")) {
            return cmd(ActionType.CLEAR_TEXT, rawUtterance)
        }
        if (matchesAny(norm, "hide keyboard", "close keyboard", "keyboard band karo", "keyboard chhupao", "keyboard hatao")) {
            return cmd(ActionType.HIDE_KEYBOARD, rawUtterance)
        }
        if (matchesAny(norm, "copy", "copy text", "copy selected text", "copy karo")) {
            return cmd(ActionType.COPY_TEXT, rawUtterance)
        }
        if (matchesAny(norm, "paste", "paste text", "paste clipboard", "paste clipboard text", "paste karo")) {
            return cmd(ActionType.PASTE_TEXT, rawUtterance)
        }

        // Type text (preserve original casing/punctuation from stripped utterance!)
        extractTypeText(stripped)?.let { textToType ->
            return ActionCommand(ActionType.TYPE_TEXT, text = textToType, rawUtterance = rawUtterance)
        }

        // Search text
        extractSearchText(stripped, norm)?.let { query ->
            return ActionCommand(ActionType.SEARCH_TEXT, text = query, rawUtterance = rawUtterance)
        }

        // 6. SCREEN READING
        if (matchesAny(norm, "read screen", "read current screen", "screen padho", "screen read karo", "kya likha hai")) {
            return cmd(ActionType.READ_SCREEN, rawUtterance)
        }
        if (matchesAny(norm, "describe screen", "describe current screen", "screen batao", "screen par kya hai", "what is on screen")) {
            return cmd(ActionType.DESCRIBE_SCREEN, rawUtterance)
        }
        if (matchesAny(norm, "identify buttons", "show buttons", "buttons batao", "list buttons", "what buttons")) {
            return ActionCommand(ActionType.IDENTIFY_ELEMENTS, elementCategory = ElementCategory.BUTTONS, rawUtterance = rawUtterance)
        }
        if (matchesAny(norm, "identify text fields", "show text fields", "text fields batao", "input fields")) {
            return ActionCommand(ActionType.IDENTIFY_ELEMENTS, elementCategory = ElementCategory.TEXT_FIELDS, rawUtterance = rawUtterance)
        }
        if (matchesAny(norm, "identify clickable", "identify clickable elements", "clickable elements", "kya click kar sakte hain")) {
            return ActionCommand(ActionType.IDENTIFY_ELEMENTS, elementCategory = ElementCategory.CLICKABLE, rawUtterance = rawUtterance)
        }
        if (matchesAny(norm, "identify scrollable", "identify scrollable sections", "scrollable sections")) {
            return ActionCommand(ActionType.IDENTIFY_ELEMENTS, elementCategory = ElementCategory.SCROLLABLE, rawUtterance = rawUtterance)
        }
        if (matchesAny(norm, "read notifications", "read accessible notifications", "notifications padho", "notifications batao")) {
            return cmd(ActionType.READ_NOTIFICATIONS, rawUtterance)
        }

        extractFindText(norm)?.let { needle ->
            return ActionCommand(ActionType.FIND_TEXT, text = needle, target = needle, rawUtterance = rawUtterance)
        }

        // 7. SETTINGS & APP CONTROL
        extractSettingsSection(norm)?.let { section ->
            return ActionCommand(ActionType.OPEN_SETTINGS, settingsSection = section, rawUtterance = rawUtterance)
        }

        extractSwitchApp(norm)?.let { appName ->
            return ActionCommand(ActionType.SWITCH_APP, appName = appName, rawUtterance = rawUtterance)
        }

        extractOpenApp(norm)?.let { appName ->
            return ActionCommand(ActionType.OPEN_APP, appName = appName, rawUtterance = rawUtterance)
        }

        // 8. TOUCH ACTIONS (double click, long press, single click / tap / dabao)
        extractDoubleClickTarget(norm)?.let { target ->
            return ActionCommand(ActionType.DOUBLE_CLICK, target = target, rawUtterance = rawUtterance)
        }

        extractLongPressTarget(norm)?.let { target ->
            return ActionCommand(ActionType.LONG_PRESS, target = target, rawUtterance = rawUtterance)
        }

        extractClickTarget(norm)?.let { target ->
            return ActionCommand(ActionType.CLICK, target = target, rawUtterance = rawUtterance)
        }

        return null
    }

    private fun cmd(type: ActionType, raw: String): ActionCommand =
        ActionCommand(action = type, rawUtterance = raw, source = CommandSource.LOCAL)

    private fun matchesAny(norm: String, vararg candidates: String): Boolean {
        return candidates.any { it == norm }
    }

    private fun extractTypeText(stripped: String): String? {
        val patterns = listOf(
            Regex("""^(?:type\s+text|type\s+karo|type|write|likho|लिखो|टाइप\s+करो|टाइप)\s+(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(.+?)\s+(?:type\s+karo|type\s+kar\s+do|likh\s+do|likho|लिख\s+दो|लिखो)$""", RegexOption.IGNORE_CASE)
        )
        for (regex in patterns) {
            val match = regex.matchEntire(stripped) ?: continue
            val value = match.groupValues[1].trim().trim('"', '\'')
            if (value.isNotEmpty()) return value
        }
        return null
    }

    private fun extractSearchText(stripped: String, norm: String): String? {
        // Avoid matching "search button click karo" or "find search and tap"
        if (norm.contains("button") || norm.contains("click") || norm.contains("tap") || norm.contains("dabao")) {
            return null
        }
        val patterns = listOf(
            Regex("""^(?:search\s+for|search\s+text|search)\s+(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(.+?)\s+(?:search\s+karo|search\s+kar\s+do)$""", RegexOption.IGNORE_CASE)
        )
        for (regex in patterns) {
            val match = regex.matchEntire(stripped) ?: continue
            val value = match.groupValues[1].trim().trim('"', '\'')
            if (value.isNotEmpty() && !value.equals("button", ignoreCase = true)) return value
        }
        return null
    }

    private fun extractFindText(norm: String): String? {
        val explicit = Regex("""^(?:find\s+text|screen\s+par\s+dhundo)\s+(.+)$""").matchEntire(norm)
        if (explicit != null) {
            return explicit.groupValues[1].trim().takeIf { it.isNotEmpty() }
        }
        val bare = Regex("""^(?:find|dhundo)\s+(.+)$""").matchEntire(norm) ?: return null
        val target = bare.groupValues[1].trim()
        if (target.contains(" and ") || target.startsWith("button") || target.split(' ').size > 4) return null
        return target.takeIf { it.isNotEmpty() }
    }

    private fun extractSettingsSection(norm: String): String? {
        val map = mapOf(
            "wifi settings" to "wifi",
            "wi-fi settings" to "wifi",
            "open wifi settings" to "wifi",
            "wifi settings kholo" to "wifi",
            "bluetooth settings" to "bluetooth",
            "open bluetooth settings" to "bluetooth",
            "bluetooth settings kholo" to "bluetooth",
            "display settings" to "display",
            "open display settings" to "display",
            "sound settings" to "sound",
            "open sound settings" to "sound",
            "accessibility settings" to "accessibility",
            "open accessibility settings" to "accessibility",
            "battery settings" to "battery",
            "open battery settings" to "battery",
            "app settings" to "apps",
            "open settings" to "main",
            "settings kholo" to "main",
            "go to settings" to "main"
        )
        return map[norm]
    }

    private fun extractSwitchApp(norm: String): String? {
        val patterns = listOf(
            Regex("""^(?:switch\s+to|switch\s+app\s+to|switch\s+application\s+to|switch\s+app)\s+(.+)$"""),
            Regex("""^(.+?)\s+(?:par\s+switch\s+karo|mein\s+jao|pe\s+switch\s+karo)$""")
        )
        for (regex in patterns) {
            val match = regex.matchEntire(norm) ?: continue
            val app = match.groupValues[1].trim()
            if (app.isNotEmpty()) return app
        }
        return null
    }

    private fun extractOpenApp(norm: String): String? {
        val patterns = listOf(
            Regex("""^(?:open|launch|start)\s+(?:the\s+)?(?:app\s+)?(.+?)(?:\s+app)?$"""),
            Regex("""^(.+?)(?:\s+app)?\s+(?:ko\s+)?(?:kholo|khol\s+do|open\s+karo|open\s+kar\s+do)$""")
        )
        for (regex in patterns) {
            val match = regex.matchEntire(norm) ?: continue
            val app = match.groupValues[1].trim()
            if (app.isNotEmpty() && app !in setOf("recent apps", "recent applications", "recents", "settings")) {
                return app
            }
        }
        return null
    }

    private fun extractDoubleClickTarget(norm: String): String? {
        val patterns = listOf(
            Regex("""^(?:double\s+click|double\s+tap)\s+(?:on\s+)?(.+)$"""),
            Regex("""^(.+?)\s+(?:par\s+|pe\s+)?(?:double\s+click|double\s+tap)(?:\s+karo|\s+kar\s+do)?$""")
        )
        for (regex in patterns) {
            val match = regex.matchEntire(norm) ?: continue
            val target = cleanTarget(match.groupValues[1])
            if (target.isNotEmpty()) return target
        }
        return null
    }

    private fun extractLongPressTarget(norm: String): String? {
        val patterns = listOf(
            Regex("""^(?:long\s+press|press\s+and\s+hold|hold)\s+(?:on\s+)?(.+)$"""),
            Regex("""^(.+?)\s+(?:par\s+|pe\s+)?(?:long\s+press|daba\s+kar\s+rakho|dabakar\s+rakho)(?:\s+karo|\s+kar\s+do)?$""")
        )
        for (regex in patterns) {
            val match = regex.matchEntire(norm) ?: continue
            val target = cleanTarget(match.groupValues[1])
            if (target.isNotEmpty()) return target
        }
        return null
    }

    private fun extractClickTarget(norm: String): String? {
        val patterns = listOf(
            Regex("""^find\s+(.+?)\s+and\s+(?:tap|click)$"""),
            Regex("""^find\s+button\s+(?:by\s+text\s+|by\s+description\s+)?(.+)$"""),
            Regex("""^(?:single\s+click|click|tap|press|select)\s+(?:on\s+|at\s+)?(.+)$"""),
            Regex("""^(.+?)\s+(?:par\s+|pe\s+|ko\s+)?(?:click\s+karo|click\s+kar\s+do|tap\s+karo|tap\s+kar\s+do|dabao|daba\s+do|select\s+karo)$""")
        )
        for (regex in patterns) {
            val match = regex.matchEntire(norm) ?: continue
            val target = cleanTarget(match.groupValues[1])
            if (target.isNotEmpty()) return target
        }
        return null
    }

    private fun cleanTarget(raw: String): String {
        return raw.trim()
            .removePrefix("the ")
            .removeSuffix(" button")
            .removeSuffix(" icon")
            .removeSuffix(" option")
            .trim()
    }
}

/**
 * Strictly validates structured JSON returned by an AI model before execution.
 * Rejects arbitrary shell commands, unknown action types, and malformed parameters.
 */
object ActionJsonValidator {

    private val forbiddenKeyOrValuePatterns = listOf(
        Regex("\\b(?:shell|exec|runtime|su|sudo|adb|chmod|chown|rm\\s+-rf|bash|sh\\s+-c|system_command)\\b", RegexOption.IGNORE_CASE)
    )

    sealed class ValidationResult {
        data class Valid(val command: ActionCommand) : ValidationResult()
        data class Invalid(val error: String) : ValidationResult()
    }

    fun parseAndValidate(
        rawResponse: String,
        rawUtterance: String = "",
        source: CommandSource = CommandSource.AI_TEXT
    ): ValidationResult {
        val cleaned = extractJsonObject(rawResponse)
            ?: return ValidationResult.Invalid("AI response did not contain a valid JSON object.")

        val json = try {
            JSONObject(cleaned)
        } catch (e: Exception) {
            return ValidationResult.Invalid("Malformed JSON from AI: ${e.message}")
        }

        // Security check: never allow arbitrary shell/exec commands in action field or keys
        val actionRaw = json.optString("action", "").trim()
        if (actionRaw.isBlank()) {
            return ValidationResult.Invalid("Missing required 'action' field in AI response.")
        }

        if (forbiddenKeyOrValuePatterns.any { it.containsMatchIn(actionRaw) } ||
            json.has("shell") || json.has("shell_command") || json.has("exec") || json.has("adb")
        ) {
            return ValidationResult.Invalid("Blocked forbidden shell or system command from AI response.")
        }

        val actionType = ActionType.fromWireName(actionRaw)
            ?: return ValidationResult.Invalid("Unsupported action type: '$actionRaw'.")

        val target = json.optString("target", "").trim().takeIf { it.isNotEmpty() }?.take(120)
        val text = json.optString("text", "").takeIf { it.isNotEmpty() }?.take(500)
        val appName = json.optString("app_name", "").trim().takeIf { it.isNotEmpty() }?.take(80)
        val settingsSection = json.optString("settings_section", "").trim().takeIf { it.isNotEmpty() }?.take(60)
        val directionRaw = json.optString("direction", "").trim().takeIf { it.isNotEmpty() }
        val direction = Direction.fromWireName(directionRaw)
        val message = json.optString("message", "").trim().takeIf { it.isNotEmpty() }?.take(300)
        val category = ElementCategory.fromWireName(json.optString("category", "").trim())
        val durationMs = if (json.has("duration_ms")) json.optLong("duration_ms", 1000L).coerceIn(200L, 10_000L) else null
        val targetIndex = if (json.has("target_index")) json.optInt("target_index", -1).takeIf { it >= 0 } else null

        // Parameter validation per action
        when (actionType) {
            ActionType.CLICK, ActionType.DOUBLE_CLICK, ActionType.LONG_PRESS -> {
                if (target.isNullOrBlank() && targetIndex == null) {
                    return ValidationResult.Invalid("Action '${actionType.wireName}' requires 'target' or 'target_index'.")
                }
            }
            ActionType.SCROLL -> {
                if (direction == null || direction !in setOf(Direction.UP, Direction.DOWN, Direction.TOP, Direction.BOTTOM)) {
                    return ValidationResult.Invalid("Action 'scroll' requires direction: up, down, top, or bottom.")
                }
            }
            ActionType.SWIPE -> {
                if (direction == null || direction !in setOf(Direction.LEFT, Direction.RIGHT, Direction.UP, Direction.DOWN)) {
                    return ValidationResult.Invalid("Action 'swipe' requires direction: left, right, up, or down.")
                }
            }
            ActionType.TYPE_TEXT, ActionType.SEARCH_TEXT -> {
                if (text.isNullOrBlank()) {
                    return ValidationResult.Invalid("Action '${actionType.wireName}' requires non-empty 'text'.")
                }
            }
            ActionType.FIND_TEXT -> {
                if (text.isNullOrBlank() && target.isNullOrBlank()) {
                    return ValidationResult.Invalid("Action 'find_text' requires 'text' or 'target'.")
                }
            }
            ActionType.OPEN_APP, ActionType.SWITCH_APP -> {
                if (appName.isNullOrBlank() && target.isNullOrBlank()) {
                    return ValidationResult.Invalid("Action '${actionType.wireName}' requires 'app_name'.")
                }
            }
            else -> Unit
        }

        val command = ActionCommand(
            action = actionType,
            target = target,
            direction = direction,
            text = text,
            appName = appName ?: if (actionType == ActionType.OPEN_APP || actionType == ActionType.SWITCH_APP) target else null,
            settingsSection = settingsSection,
            elementCategory = category,
            durationMs = durationMs,
            message = message,
            targetIndex = targetIndex,
            rawUtterance = rawUtterance,
            source = source
        )
        return ValidationResult.Valid(command)
    }

    internal fun extractJsonObject(raw: String): String? {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start == -1 || end == -1 || end <= start) return null
        return trimmed.substring(start, end + 1)
    }
}
