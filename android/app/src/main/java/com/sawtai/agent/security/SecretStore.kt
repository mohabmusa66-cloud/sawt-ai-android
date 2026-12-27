package com.sawtai.agent.security

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Stores user-provided API tokens encrypted locally inside Android Keystore
 * (never hardcoded in the APK and never sent anywhere other than the selected provider).
 */
class SecretStore(context: Context) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "layla_secrets_encrypted",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    var openAiApiKey: String
        get() = prefs.getString(KEY_OPENAI, "") ?: ""
        set(value) = prefs.edit().putString(KEY_OPENAI, value.trim()).apply()

    /** Optional free Groq (gsk_...), Gemini (AIza...), OpenRouter (sk-or-...), or OpenAI (sk-...) key */
    var smartAiApiKey: String
        get() = prefs.getString(KEY_SMART_AI, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SMART_AI, value.trim()).apply()

    /** Optional free HuggingFace token (hf_...) for higher VoiceTut-TTS ZeroGPU quota */
    var hfToken: String
        get() = prefs.getString(KEY_HF_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_HF_TOKEN, value.trim()).apply()

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_OPENAI = "openai_api_key"
        private const val KEY_SMART_AI = "smart_ai_api_key"
        private const val KEY_HF_TOKEN = "hf_token"
    }
}
