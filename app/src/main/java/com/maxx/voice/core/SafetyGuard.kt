/* Confirmation gates and emergency stop safety checks */
package com.maxx.voice.core

import com.maxx.voice.*
import com.maxx.voice.ui.*
import java.util.concurrent.atomic.AtomicBoolean

data class SafetyAssessment(
    val risk: SafetyRisk,
    val reason: String? = null
)

/**
 * Enforces Maxx's safety rules:
 * - Emergency stop flag
 * - Duplicate command debounce protection
 * - No automatic password entry
 * - Explicit confirmation for destructive, financial, or message-sending actions
 */
class SafetyGuard(
    private val duplicateWindowMs: Long = 1_800L,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val emergencyStopped = AtomicBoolean(false)
    private var lastCommandSignature: String = ""
    private var lastCommandTimeMs: Long = 0L

    private val destructiveKeywords = listOf(
        "delete", "remove", "uninstall", "erase", "format", "factory reset",
        "clear data", "deactivate", "mitao", "hatao", "permanently"
    )

    private val financialKeywords = listOf(
        "pay", "payment", "upi", "transfer", "checkout", "place order",
        "buy now", "purchase", "confirm order", "bhugtan", "paise bhejo", "send money"
    )

    private val messagingKeywords = listOf(
        "send", "send message", "send email", "post", "publish", "tweet",
        "bhejo", "bhej do", "message bhejo", "mail bhejo"
    )

    fun triggerEmergencyStop() {
        emergencyStopped.set(true)
    }

    fun clearEmergencyStop() {
        emergencyStopped.set(false)
    }

    fun isEmergencyStopped(): Boolean = emergencyStopped.get()

    fun isDuplicateCommand(command: ActionCommand): Boolean {
        if (command.action in setOf(ActionType.STOP, ActionType.CANCEL, ActionType.CONFIRM, ActionType.REPEAT_LAST)) {
            return false
        }
        val now = clock()
        val sig = "${command.action.wireName}|${command.target.orEmpty().lowercase()}|${command.direction?.wireName.orEmpty()}|${command.text.orEmpty()}|${command.appName.orEmpty().lowercase()}"
        val duplicate = sig == lastCommandSignature && (now - lastCommandTimeMs) < duplicateWindowMs
        if (!duplicate) {
            lastCommandSignature = sig
            lastCommandTimeMs = now
        }
        return duplicate
    }

    fun evaluate(command: ActionCommand, resolvedTarget: UiElement? = null): SafetyAssessment {
        if (emergencyStopped.get() && command.action != ActionType.STOP) {
            return SafetyAssessment(SafetyRisk.BLOCKED, "Emergency stop is active.")
        }

        // Never allow automatic password entry
        if (resolvedTarget?.isPassword == true && command.action in setOf(ActionType.TYPE_TEXT, ActionType.PASTE_TEXT)) {
            return SafetyAssessment(
                SafetyRisk.BLOCKED,
                "Maxx cannot automatically enter or paste passwords."
            )
        }

        val combinedText = listOfNotNull(
            command.target,
            command.text,
            resolvedTarget?.text,
            resolvedTarget?.contentDescription,
            command.rawUtterance
        ).joinToString(" ").lowercase()

        if (command.action in setOf(ActionType.CLICK, ActionType.DOUBLE_CLICK, ActionType.LONG_PRESS, ActionType.PRESS_ENTER)) {
            if (financialKeywords.any { matchesWordOrPhrase(combinedText, it) }) {
                return SafetyAssessment(
                    SafetyRisk.NEEDS_CONFIRMATION,
                    "This looks like a payment or financial action. Say 'Confirm' or tap Confirm to proceed."
                )
            }
            if (destructiveKeywords.any { matchesWordOrPhrase(combinedText, it) }) {
                return SafetyAssessment(
                    SafetyRisk.NEEDS_CONFIRMATION,
                    "This looks like a destructive action. Say 'Confirm' or tap Confirm to proceed."
                )
            }
            if (messagingKeywords.any { matchesWordOrPhrase(combinedText, it) }) {
                return SafetyAssessment(
                    SafetyRisk.NEEDS_CONFIRMATION,
                    "This will send a message or post content. Say 'Confirm' or tap Confirm to proceed."
                )
            }
        }

        return SafetyAssessment(SafetyRisk.SAFE)
    }

    private fun matchesWordOrPhrase(haystack: String, phrase: String): Boolean {
        val escaped = Regex.escape(phrase)
        return Regex("""(?<![a-z0-9])$escaped(?![a-z0-9])""").containsMatchIn(haystack)
    }
}
