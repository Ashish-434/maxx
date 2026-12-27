/* Encrypted local settings storage */
package com.maxx.voice.core

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.maxx.voice.*
import com.maxx.voice.ui.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences = createSecurePrefs(context.applicationContext)

    private val _apiConfig = MutableStateFlow(loadApiConfig())
    val apiConfig: StateFlow<ApiConfig> = _apiConfig.asStateFlow()

    private val _continuousMode = MutableStateFlow(prefs.getBoolean(KEY_CONTINUOUS_MODE, false))
    val continuousMode: StateFlow<Boolean> = _continuousMode.asStateFlow()

    private val _speechLocale = MutableStateFlow(prefs.getString(KEY_SPEECH_LOCALE, "en-IN") ?: "en-IN")
    val speechLocale: StateFlow<String> = _speechLocale.asStateFlow()

    fun saveApiConfig(config: ApiConfig) {
        prefs.edit()
            .putString(KEY_PROVIDER, config.provider.name)
            .putString(KEY_API_URL, config.apiUrl.trim())
            .putString(KEY_API_KEY, config.apiKey.trim())
            .putString(KEY_MODEL, config.model.trim())
            .putBoolean(KEY_VISION_FALLBACK, config.visionFallbackEnabled)
            .apply()
        _apiConfig.value = config.copy(
            apiUrl = config.apiUrl.trim(),
            apiKey = config.apiKey.trim(),
            model = config.model.trim()
        )
    }

    fun setContinuousMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CONTINUOUS_MODE, enabled).apply()
        _continuousMode.value = enabled
    }

    fun setSpeechLocale(localeTag: String) {
        prefs.edit().putString(KEY_SPEECH_LOCALE, localeTag).apply()
        _speechLocale.value = localeTag
    }

    private fun loadApiConfig(): ApiConfig {
        val provider = AiProvider.fromName(prefs.getString(KEY_PROVIDER, AiProvider.OPENAI.name))
        return ApiConfig(
            provider = provider,
            apiUrl = prefs.getString(KEY_API_URL, provider.defaultUrl) ?: provider.defaultUrl,
            apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            model = prefs.getString(KEY_MODEL, provider.defaultModel) ?: provider.defaultModel,
            visionFallbackEnabled = prefs.getBoolean(KEY_VISION_FALLBACK, false)
        )
    }

    private fun createSecurePrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            context.getSharedPreferences("${PREFS_NAME}_fallback", Context.MODE_PRIVATE)
        }
    }

    companion object {
        private const val PREFS_NAME = "maxx_secure_prefs"
        private const val KEY_PROVIDER = "ai_provider"
        private const val KEY_API_URL = "ai_api_url"
        private const val KEY_API_KEY = "ai_api_key"
        private const val KEY_MODEL = "ai_model"
        private const val KEY_VISION_FALLBACK = "ai_vision_fallback"
        private const val KEY_CONTINUOUS_MODE = "continuous_mode"
        private const val KEY_SPEECH_LOCALE = "speech_locale"
    }
}
