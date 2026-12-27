/* Android SpeechRecognizer and TextToSpeech controller */
package com.maxx.voice.core

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.maxx.voice.*
import com.maxx.voice.ui.*
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages Android SpeechRecognizer and TextToSpeech with:
 * - Natural Hindi / English / Hinglish recognition (en-IN / hi-IN)
 * - Automatic mic pause while speaking TTS feedback
 * - Continuous conversation mode with clean restart after TTS finishes
 * - Repeat last response support
 */
class VoiceController(
    private val context: Context,
    private val onTranscriptReady: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false
    private var continuousMode: Boolean = false
    private var speechLocaleTag: String = "en-IN"

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _voiceStatus = MutableStateFlow("Idle")
    val voiceStatus: StateFlow<String> = _voiceStatus.asStateFlow()

    var lastSpokenResponse: String = ""
        private set

    init {
        initTts()
    }

    private fun initTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.language = Locale("en", "IN")
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                        if (continuousMode) {
                            mainHandler.postDelayed({ startListening() }, 350L)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                    }
                })
            }
        }
    }

    fun setContinuousMode(enabled: Boolean) {
        continuousMode = enabled
    }

    fun setLocale(localeTag: String) {
        speechLocaleTag = localeTag
        if (ttsReady) {
            tts?.language = Locale.forLanguageTag(localeTag)
        }
    }

    fun startListening() {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                _voiceStatus.value = "Speech recognition unavailable on this device"
                _isListening.value = false
                return@post
            }
            tts?.stop()
            _isSpeaking.value = false

            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext).apply {
                    setRecognitionListener(recognitionListener)
                }
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLocaleTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, speechLocaleTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }

            _partialTranscript.value = ""
            _voiceStatus.value = "Listening..."
            _isListening.value = true
            try {
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                _isListening.value = false
                _voiceStatus.value = "Mic error: ${e.message}"
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            _isListening.value = false
            _partialTranscript.value = ""
            _voiceStatus.value = "Idle"
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }
    }

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        lastSpokenResponse = clean
        mainHandler.post {
            if (_isListening.value) {
                try {
                    speechRecognizer?.cancel()
                } catch (_: Exception) {
                }
                _isListening.value = false
            }
            if (ttsReady) {
                val utteranceId = UUID.randomUUID().toString()
                tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            }
        }
    }

    fun stopAll() {
        continuousMode = false
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
                tts?.stop()
            } catch (_: Exception) {
            }
            _isListening.value = false
            _isSpeaking.value = false
            _partialTranscript.value = ""
            _voiceStatus.value = "Stopped"
        }
    }

    fun release() {
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                tts?.shutdown()
            } catch (_: Exception) {
            }
            speechRecognizer = null
            tts = null
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _voiceStatus.value = "Listening..."
        }

        override fun onBeginningOfSpeech() {
            _voiceStatus.value = "Hearing voice..."
        }

        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _voiceStatus.value = "Processing..."
        }

        override fun onError(error: Int) {
            _isListening.value = false
            val label = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that"
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network error"
                else -> "Listening paused ($error)"
            }
            _voiceStatus.value = label
            if (continuousMode && error in setOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                mainHandler.postDelayed({ startListening() }, 900L)
            }
        }

        override fun onResults(results: Bundle?) {
            _isListening.value = false
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
            _partialTranscript.value = ""
            if (best.isNotEmpty()) {
                _voiceStatus.value = "Heard: $best"
                onTranscriptReady(best)
            } else {
                _voiceStatus.value = "Idle"
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                _partialTranscript.value = partial
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
