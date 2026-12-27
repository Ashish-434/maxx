/* Optional user-configured AI API client */
package com.maxx.voice.core

import com.maxx.voice.*
import com.maxx.voice.ui.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class ConnectionTestResult(
    val success: Boolean,
    val message: String,
    val latencyMs: Long = 0L
)

sealed class AiInterpretResult {
    data class Success(val command: ActionCommand) : AiInterpretResult()
    data class Failure(val error: String) : AiInterpretResult()
}

/**
 * Lightweight, multi-provider AI API client (OpenAI-compatible & Google Gemini).
 * Never hardcodes credentials; always reads the user's ApiConfig at call time.
 */
class AiApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun testConnection(config: ApiConfig): ConnectionTestResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext ConnectionTestResult(false, "Please enter API URL, API Key, and Model.")
        }
        val start = System.currentTimeMillis()
        try {
            val raw = executePrompt(
                config = config,
                systemPrompt = "Reply with ONLY valid JSON: {\"action\":\"wait\",\"duration_ms\":500}",
                userPrompt = "ping",
                screenshotBase64 = null
            )
            val latency = System.currentTimeMillis() - start
            when (val validated = ActionJsonValidator.parseAndValidate(raw, "ping")) {
                is ActionJsonValidator.ValidationResult.Valid ->
                    ConnectionTestResult(true, "Connected to ${config.provider.displayName} (${config.model}) in ${latency}ms.", latency)
                is ActionJsonValidator.ValidationResult.Invalid ->
                    ConnectionTestResult(true, "API responded in ${latency}ms, but JSON test returned: ${validated.error}", latency)
            }
        } catch (e: Exception) {
            ConnectionTestResult(false, "Connection failed: ${e.message ?: "Unknown error"}")
        }
    }

    suspend fun interpretCommand(
        utterance: String,
        snapshot: ScreenSnapshot?,
        config: ApiConfig,
        screenshotBase64: String? = null
    ): AiInterpretResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext AiInterpretResult.Failure(
                "AI API is not configured. Open API Settings to add your API key, or use built-in voice commands."
            )
        }

        val userPrompt = buildString {
            appendLine("User voice command (Hindi/English/Hinglish): \"$utterance\"")
            if (snapshot != null) {
                appendLine()
                appendLine("Current accessible Android screen:")
                appendLine(snapshot.toCompactPromptSummary())
            } else {
                appendLine("No accessibility tree available.")
            }
            if (screenshotBase64 != null) {
                appendLine("A screenshot of the current screen is attached. Identify the element label/text to target; never invent raw coordinates.")
            }
        }

        return@withContext try {
            val raw = executePrompt(
                config = config,
                systemPrompt = SYSTEM_PROMPT,
                userPrompt = userPrompt,
                screenshotBase64 = screenshotBase64
            )
            val source = if (screenshotBase64 != null) CommandSource.AI_VISION else CommandSource.AI_TEXT
            when (val result = ActionJsonValidator.parseAndValidate(raw, utterance, source)) {
                is ActionJsonValidator.ValidationResult.Valid -> AiInterpretResult.Success(result.command)
                is ActionJsonValidator.ValidationResult.Invalid -> AiInterpretResult.Failure(result.error)
            }
        } catch (e: Exception) {
            AiInterpretResult.Failure("AI request failed: ${e.message ?: "Network error"}")
        }
    }

    private fun executePrompt(
        config: ApiConfig,
        systemPrompt: String,
        userPrompt: String,
        screenshotBase64: String?
    ): String {
        return when (config.provider.wireFormat) {
            ProviderWireFormat.OPENAI_COMPATIBLE -> callOpenAiCompatible(config, systemPrompt, userPrompt, screenshotBase64)
            ProviderWireFormat.GEMINI -> callGemini(config, systemPrompt, userPrompt, screenshotBase64)
        }
    }

    private fun callOpenAiCompatible(
        config: ApiConfig,
        systemPrompt: String,
        userPrompt: String,
        screenshotBase64: String?
    ): String {
        val userContent: Any = if (screenshotBase64 != null) {
            JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", userPrompt))
                put(
                    JSONObject().put("type", "image_url").put(
                        "image_url",
                        JSONObject().put("url", "data:image/jpeg;base64,$screenshotBase64")
                    )
                )
            }
        } else {
            userPrompt
        }

        val bodyJson = JSONObject().apply {
            put("model", config.model)
            put("temperature", 0.0)
            put("max_tokens", 220)
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", systemPrompt))
                    put(JSONObject().put("role", "user").put("content", userContent))
                }
            )
        }

        val request = Request.Builder()
            .url(config.apiUrl)
            .addHeader("Authorization", "Bearer ${config.apiKey}")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}: ${responseBody.take(200)}")
            }
            val parsed = JSONObject(responseBody)
            return parsed.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
        }
    }

    private fun callGemini(
        config: ApiConfig,
        systemPrompt: String,
        userPrompt: String,
        screenshotBase64: String?
    ): String {
        val baseUrl = config.apiUrl.trimEnd('/')
        val url = if (baseUrl.contains(":generateContent")) {
            "$baseUrl?key=${config.apiKey}"
        } else {
            "$baseUrl/models/${config.model}:generateContent?key=${config.apiKey}"
        }

        val parts = JSONArray().apply {
            put(JSONObject().put("text", userPrompt))
            if (screenshotBase64 != null) {
                put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", "image/jpeg")
                            .put("data", screenshotBase64)
                    )
                )
            }
        }

        val bodyJson = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.0)
                    .put("maxOutputTokens", 220)
                    .put("responseMimeType", "application/json")
            )
        }

        val request = Request.Builder()
            .url(url)
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}: ${responseBody.take(200)}")
            }
            val parsed = JSONObject(responseBody)
            return parsed.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
        }
    }

    companion object {
        private val SYSTEM_PROMPT = """
            You are Maxx, a strict Android accessibility action translator.
            Convert the user's Hindi, English, or Hinglish voice command into ONE valid JSON object.
            Return ONLY raw JSON with no markdown or extra prose.

            Allowed actions:
            - {"action":"click","target":"<exact label>"} or {"action":"click","target_index":<int>}
            - {"action":"double_click","target":"<exact label>"}
            - {"action":"long_press","target":"<exact label>"}
            - {"action":"swipe","direction":"left|right|up|down"}
            - {"action":"scroll","direction":"up|down|top|bottom"}
            - {"action":"back"}
            - {"action":"home"}
            - {"action":"recents"}
            - {"action":"type_text","text":"<text>"}
            - {"action":"search_text","text":"<query>"}
            - {"action":"press_enter"}
            - {"action":"clear_text"}
            - {"action":"hide_keyboard"}
            - {"action":"next_element"} / {"action":"previous_element"}
            - {"action":"next_input"} / {"action":"previous_input"}
            - {"action":"copy_text"} / {"action":"paste_text"}
            - {"action":"read_screen"} / {"action":"describe_screen"} / {"action":"read_notifications"}
            - {"action":"identify_elements","category":"buttons|text_fields|clickable|scrollable|all"}
            - {"action":"find_text","text":"<text>"}
            - {"action":"open_app","app_name":"<App Name>"}
            - {"action":"switch_app","app_name":"<App Name>"}
            - {"action":"open_settings","settings_section":"main|wifi|bluetooth|display|sound|accessibility|battery|apps"}
            - {"action":"wait","duration_ms":1000}
            - {"action":"stop"}
            - {"action":"ask_clarification","message":"<short question>"}

            Rules:
            1. Never invent screen coordinates.
            2. Never output shell commands.
            3. If two elements match equally or the request is ambiguous, return ask_clarification.
            4. Prefer matching exact labels from the provided screen elements.
        """.trimIndent()
    }
}
