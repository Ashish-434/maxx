/* Central coordinator connecting voice, parser, AI, and actions */
package com.maxx.voice.core

import android.content.Context
import com.maxx.voice.*
import com.maxx.voice.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class MaxxUiState(
    val lastCommand: String = "",
    val lastResponse: String = "Ready. Tap the microphone or type a command in Hindi, English, or Hinglish.",
    val actionStatus: String = "Idle",
    val isBusy: Boolean = false,
    val pendingConfirmation: PendingConfirmation? = null,
    val pendingDisambiguation: PendingDisambiguation? = null
)

/**
 * Coordinates voice/text input, local command parsing, AI API fallback,
 * optional MediaProjection visual fallback, safety confirmation, disambiguation,
 * execution timeouts, and spoken feedback.
 */
class MaxxOrchestrator(
    context: Context,
    val settingsRepository: SettingsRepository,
    val screenCaptureManager: ScreenCaptureManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val safetyGuard = SafetyGuard()
    private val aiClient = AiApiClient()
    private val executionEngine = ActionExecutionEngine(context.applicationContext, safetyGuard)

    val voiceController = VoiceController(context.applicationContext) { transcript ->
        handleCommandInput(transcript)
    }

    private val _uiState = MutableStateFlow(MaxxUiState())
    val uiState: StateFlow<MaxxUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null

    init {
        voiceController.setContinuousMode(settingsRepository.continuousMode.value)
        voiceController.setLocale(settingsRepository.speechLocale.value)
    }

    fun toggleListening() {
        safetyGuard.clearEmergencyStop()
        if (voiceController.isListening.value) {
            voiceController.stopListening()
        } else {
            voiceController.startListening()
        }
    }

    fun setContinuousMode(enabled: Boolean) {
        settingsRepository.setContinuousMode(enabled)
        voiceController.setContinuousMode(enabled)
    }

    fun setSpeechLocale(localeTag: String) {
        settingsRepository.setSpeechLocale(localeTag)
        voiceController.setLocale(localeTag)
    }

    fun emergencyStop() {
        safetyGuard.triggerEmergencyStop()
        activeJob?.cancel()
        activeJob = null
        voiceController.stopAll()
        settingsRepository.setContinuousMode(false)
        _uiState.update {
            it.copy(
                isBusy = false,
                actionStatus = "Emergency Stop activated",
                lastResponse = "Stopped all Maxx actions and listening.",
                pendingConfirmation = null,
                pendingDisambiguation = null
            )
        }
    }

    fun confirmPendingAction() {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.update { it.copy(pendingConfirmation = null) }
        safetyGuard.clearEmergencyStop()
        launchCommandExecution(pending.command.copy(source = CommandSource.CONFIRMATION), bypassConfirmation = true)
    }

    fun cancelPendingAction() {
        _uiState.update {
            it.copy(
                pendingConfirmation = null,
                pendingDisambiguation = null,
                actionStatus = "Cancelled",
                lastResponse = "Cancelled the pending action."
            )
        }
        voiceController.speak("Cancelled.")
    }

    fun selectDisambiguationOption(element: UiElement) {
        val pending = _uiState.value.pendingDisambiguation ?: return
        _uiState.update { it.copy(pendingDisambiguation = null) }
        safetyGuard.clearEmergencyStop()
        launchCommandExecution(
            pending.originalCommand.copy(target = element.displayLabel, targetIndex = element.index, source = CommandSource.DISAMBIGUATION),
            bypassConfirmation = false,
            explicitTarget = element
        )
    }

    suspend fun testApiConnection(config: ApiConfig): ConnectionTestResult {
        return aiClient.testConnection(config)
    }

    fun handleCommandInput(rawText: String) {
        val input = rawText.trim()
        if (input.isEmpty()) return

        _uiState.update { it.copy(lastCommand = input) }

        // Check pending disambiguation first ("1", "2", "first", or exact label)
        val disambig = _uiState.value.pendingDisambiguation
        if (disambig != null) {
            val chosen = matchDisambiguationReply(input, disambig.candidates)
            if (chosen != null) {
                selectDisambiguationOption(chosen)
                return
            }
        }

        val localCommand = LocalCommandParser.parse(input)

        // Handle voice/meta control commands immediately
        if (localCommand != null) {
            when (localCommand.action) {
                ActionType.STOP -> {
                    emergencyStop()
                    return
                }
                ActionType.STOP_LISTENING -> {
                    setContinuousMode(false)
                    voiceController.stopListening()
                    updateResponse("Stopped listening.", "Idle")
                    return
                }
                ActionType.START_LISTENING -> {
                    safetyGuard.clearEmergencyStop()
                    voiceController.startListening()
                    return
                }
                ActionType.CANCEL -> {
                    cancelPendingAction()
                    return
                }
                ActionType.CONFIRM -> {
                    if (_uiState.value.pendingConfirmation != null) {
                        confirmPendingAction()
                    } else {
                        updateResponse("There is no pending action to confirm.", "Idle")
                    }
                    return
                }
                ActionType.REPEAT_LAST -> {
                    val last = voiceController.lastSpokenResponse.ifBlank { _uiState.value.lastResponse }
                    voiceController.speak(last)
                    return
                }
                else -> Unit
            }
        }

        // Clear any stale emergency stop when the user gives a new deliberate command
        safetyGuard.clearEmergencyStop()

        if (localCommand != null) {
            if (safetyGuard.isDuplicateCommand(localCommand)) {
                _uiState.update { it.copy(actionStatus = "Ignored duplicate command") }
                return
            }
            launchCommandExecution(localCommand)
            return
        }

        // Delegate complex/ambiguous natural language commands to the configured AI API
        activeJob?.cancel()
        activeJob = scope.launch {
            _uiState.update { it.copy(isBusy = true, actionStatus = "Understanding command with AI...") }
            val config = settingsRepository.apiConfig.value
            val snapshot = MaxxAccessibilityService.instance?.captureScreenSnapshot()

            // Optional MediaProjection fallback ONLY if accessibility info is insufficient AND user authorized it
            val screenshotBase64 = if (
                config.visionFallbackEnabled &&
                screenCaptureManager.isAuthorized.value &&
                (snapshot == null || !snapshot.hasSufficientAccessibilityInfo())
            ) {
                _uiState.update { it.copy(actionStatus = "Capturing visual screen context...") }
                screenCaptureManager.captureSingleFrameBase64()
            } else {
                null
            }

            val aiResult = withTimeoutOrNull(22_000L) {
                aiClient.interpretCommand(input, snapshot, config, screenshotBase64)
            } ?: AiInterpretResult.Failure("AI request timed out. Please try again.")

            when (aiResult) {
                is AiInterpretResult.Success -> {
                    if (safetyGuard.isDuplicateCommand(aiResult.command)) {
                        _uiState.update { it.copy(isBusy = false, actionStatus = "Ignored duplicate command") }
                    } else {
                        executeAndPublish(aiResult.command, bypassConfirmation = false, explicitTarget = null)
                    }
                }
                is AiInterpretResult.Failure -> {
                    _uiState.update { it.copy(isBusy = false) }
                    updateResponse(aiResult.error, "AI error")
                }
            }
        }
    }

    private fun launchCommandExecution(
        command: ActionCommand,
        bypassConfirmation: Boolean = false,
        explicitTarget: UiElement? = null
    ) {
        activeJob?.cancel()
        activeJob = scope.launch {
            executeAndPublish(command, bypassConfirmation, explicitTarget)
        }
    }

    private suspend fun executeAndPublish(
        command: ActionCommand,
        bypassConfirmation: Boolean,
        explicitTarget: UiElement?
    ) {
        _uiState.update {
            it.copy(
                isBusy = true,
                actionStatus = "Executing ${command.action.wireName}...",
                pendingConfirmation = null,
                pendingDisambiguation = null
            )
        }

        val result: ActionResult = withTimeoutOrNull(12_000L) {
            executionEngine.execute(command, bypassConfirmation, explicitTarget)
        } ?: ActionResult(false, "Action timed out. Please try again.")

        _uiState.update { state ->
            state.copy(
                isBusy = false,
                actionStatus = if (result.success) "Done (${command.action.wireName})" else "Attention needed",
                lastResponse = result.spokenFeedback,
                pendingConfirmation = if (result.needsConfirmation && result.pendingCommand != null) {
                    PendingConfirmation(
                        command = result.pendingCommand,
                        prompt = result.spokenFeedback,
                        reason = result.confirmationReason ?: "Confirmation required"
                    )
                } else {
                    null
                },
                pendingDisambiguation = if (result.needsClarification && result.clarificationOptions.isNotEmpty()) {
                    PendingDisambiguation(
                        originalCommand = command,
                        candidates = result.clarificationOptions,
                        prompt = result.spokenFeedback
                    )
                } else {
                    null
                }
            )
        }
        voiceController.speak(result.spokenFeedback)
    }

    private fun updateResponse(message: String, status: String) {
        _uiState.update { it.copy(lastResponse = message, actionStatus = status) }
        voiceController.speak(message)
    }

    private fun matchDisambiguationReply(raw: String, candidates: List<UiElement>): UiElement? {
        val norm = HinglishNormalizer.normalizeForMatching(raw)
        val index = when {
            norm in setOf("1", "first", "one", "option 1", "1st", "pehla") -> 0
            norm in setOf("2", "second", "two", "option 2", "2nd", "doosra", "dusra") -> 1
            norm in setOf("3", "third", "three", "option 3", "3rd", "teesra", "tisra") -> 2
            norm in setOf("4", "fourth", "four", "option 4", "4th", "chautha") -> 3
            else -> null
        }
        if (index != null && index in candidates.indices) {
            return candidates[index]
        }
        return candidates.firstOrNull { el ->
            el.displayLabel.lowercase().contains(norm) || norm.contains(el.displayLabel.lowercase())
        }
    }
}
