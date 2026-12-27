package com.sawtai.agent.data

import android.content.Context
import com.sawtai.agent.BuildConfig
import com.sawtai.agent.model.HistoryEntry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("sawt_app_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    var backendUrl: String
        get() = prefs.getString(KEY_BACKEND_URL, BuildConfig.DEFAULT_BACKEND_URL)
            ?: BuildConfig.DEFAULT_BACKEND_URL
        set(value) = prefs.edit().putString(KEY_BACKEND_URL, value.trim()).apply()

    var devAuthToken: String
        get() = prefs.getString(KEY_DEV_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DEV_TOKEN, value.trim()).apply()

    var voiceThreshold: Float
        get() = prefs.getFloat(KEY_THRESHOLD, 0.72f)
        set(value) = prefs.edit().putFloat(KEY_THRESHOLD, value.coerceIn(0.50f, 0.95f)).apply()

    var voiceprintEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOICEPRINT_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_VOICEPRINT_ENABLED, value).apply()

    var cloudConsentAccepted: Boolean
        get() = prefs.getBoolean(KEY_CONSENT_ACCEPTED, false)
        set(value) = prefs.edit().putBoolean(KEY_CONSENT_ACCEPTED, value).apply()

    var ttsEnabled: Boolean
        get() = prefs.getBoolean(KEY_TTS_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_TTS_ENABLED, value).apply()

    var localMode: Boolean
        get() = prefs.getBoolean(KEY_LOCAL_MODE, true)
        set(value) = prefs.edit().putBoolean(KEY_LOCAL_MODE, value).apply()

    var skipConfirmCallsAndWa: Boolean
        get() = prefs.getBoolean(KEY_SKIP_CONFIRM_CALLS_WA, false)
        set(value) = prefs.edit().putBoolean(KEY_SKIP_CONFIRM_CALLS_WA, value).apply()

    var freeAiEnabled: Boolean
        get() = prefs.getBoolean(KEY_FREE_AI_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_FREE_AI_ENABLED, value).apply()

    var wakeWordEnabled: Boolean
        get() = prefs.getBoolean(KEY_WAKE_WORD_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_WAKE_WORD_ENABLED, value).apply()

    var handsFreeEnabled: Boolean
        get() = prefs.getBoolean(KEY_HANDS_FREE_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_HANDS_FREE_ENABLED, value).apply()

    var floatingAvatarEnabled: Boolean
        get() = prefs.getBoolean(KEY_FLOATING_AVATAR_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_FLOATING_AVATAR_ENABLED, value).apply()

    var voiceStylePresetName: String
        get() = prefs.getString(KEY_VOICE_PRESET, "NATURAL_GPT") ?: "NATURAL_GPT"
        set(value) = prefs.edit().putString(KEY_VOICE_PRESET, value).apply()

    var selectedVoiceId: String
        get() = prefs.getString(KEY_SELECTED_VOICE_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SELECTED_VOICE_ID, value.trim()).apply()

    var openAiVoiceName: String
        get() = prefs.getString(KEY_OPENAI_VOICE_NAME, "nova") ?: "nova"
        set(value) = prefs.edit().putString(KEY_OPENAI_VOICE_NAME, value.trim().ifBlank { "nova" }).apply()

    var voiceTutEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOICETUT_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_VOICETUT_ENABLED, value).apply()

    var voiceTutSpeaker: String
        get() = prefs.getString(KEY_VOICETUT_SPEAKER, "Hanan") ?: "Hanan"
        set(value) = prefs.edit().putString(KEY_VOICETUT_SPEAKER, value.trim().ifBlank { "Hanan" }).apply()

    var voiceTutUrl: String
        get() = prefs.getString(KEY_VOICETUT_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_VOICETUT_URL, value.trim()).apply()

    fun getOrCreateUserId(): String {
        val existing = prefs.getString(KEY_USER_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "usr_${UUID.randomUUID().toString().take(12)}"
        prefs.edit().putString(KEY_USER_ID, created).apply()
        return created
    }

    fun loadHistory(): List<HistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<HistoryEntry>>(raw) }.getOrDefault(emptyList())
    }

    fun appendHistory(entry: HistoryEntry) {
        val updated = (listOf(entry) + loadHistory()).take(60)
        prefs.edit().putString(KEY_HISTORY, json.encodeToString(updated)).apply()
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_BACKEND_URL = "backend_url"
        private const val KEY_DEV_TOKEN = "dev_auth_token"
        private const val KEY_THRESHOLD = "voice_threshold"
        private const val KEY_VOICEPRINT_ENABLED = "voiceprint_enabled"
        private const val KEY_CONSENT_ACCEPTED = "cloud_consent_accepted"
        private const val KEY_TTS_ENABLED = "tts_enabled"
        private const val KEY_LOCAL_MODE = "local_standalone_mode"
        private const val KEY_SKIP_CONFIRM_CALLS_WA = "skip_confirm_calls_wa"
        private const val KEY_FREE_AI_ENABLED = "free_ai_enabled"
        private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
        private const val KEY_HANDS_FREE_ENABLED = "hands_free_enabled"
        private const val KEY_FLOATING_AVATAR_ENABLED = "floating_avatar_enabled"
        private const val KEY_VOICE_PRESET = "voice_style_preset"
        private const val KEY_SELECTED_VOICE_ID = "selected_voice_id"
        private const val KEY_OPENAI_VOICE_NAME = "openai_voice_name"
        private const val KEY_VOICETUT_ENABLED = "voicetut_enabled"
        private const val KEY_VOICETUT_SPEAKER = "voicetut_speaker"
        private const val KEY_VOICETUT_URL = "voicetut_url"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_HISTORY = "command_history"
    }
}
