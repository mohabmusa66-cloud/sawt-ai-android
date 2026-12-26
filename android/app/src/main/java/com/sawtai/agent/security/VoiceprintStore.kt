package com.sawtai.agent.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Stores the user's multi-template voiceprint profile encrypted locally inside Android Keystore.
 * Voiceprint embeddings NEVER leave the device.
 */
class VoiceprintStore(context: Context) {
    private val prefs: SharedPreferences = createEncryptedPrefs(context)

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun saveProfile(profile: VoiceprintProfile) {
        val encodedCentroid = Json.encodeToString(profile.centroid.toList())
        val encodedTemplates = Json.encodeToString(profile.templates.map { it.toList() })
        prefs.edit()
            .putString(KEY_CENTROID, encodedCentroid)
            .putString(KEY_TEMPLATES, encodedTemplates)
            .putString(KEY_MODEL_NAME, profile.modelName)
            .putFloat(KEY_CALIBRATED_THRESHOLD, profile.calibratedThreshold)
            .putInt(KEY_SAMPLE_COUNT, profile.templates.size)
            .putLong(KEY_ENROLLED_AT, System.currentTimeMillis())
            .apply()
    }

    fun saveCentroid(centroid: FloatArray, sampleCount: Int) {
        saveProfile(VoiceprintProfile(centroid, listOf(centroid), "legacy"))
        prefs.edit().putInt(KEY_SAMPLE_COUNT, sampleCount).apply()
    }

    fun loadProfile(expectedModelName: String? = null): VoiceprintProfile? {
        val rawCentroid = prefs.getString(KEY_CENTROID, null) ?: return null
        val savedModel = prefs.getString(KEY_MODEL_NAME, "legacy") ?: "legacy"
        if (expectedModelName != null && savedModel != expectedModelName) {
            return null // Prompt clean re-enrollment when DSP extractor upgrades
        }
        return runCatching {
            val centroid = Json.decodeFromString<List<Float>>(rawCentroid).toFloatArray()
            val rawTemplates = prefs.getString(KEY_TEMPLATES, null)
            val templates = if (rawTemplates != null) {
                Json.decodeFromString<List<List<Float>>>(rawTemplates).map { it.toFloatArray() }
            } else {
                listOf(centroid)
            }
            val calibrated = prefs.getFloat(KEY_CALIBRATED_THRESHOLD, 0.72f).coerceIn(0.60f, 0.90f)
            VoiceprintProfile(centroid, templates, savedModel, calibrated)
        }.getOrNull()
    }

    fun loadCentroid(): FloatArray? = loadProfile()?.centroid

    fun isEnrolled(expectedModelName: String? = null): Boolean = loadProfile(expectedModelName) != null

    fun needsUpgrade(expectedModelName: String): Boolean =
        prefs.getString(KEY_CENTROID, null) != null &&
            prefs.getString(KEY_MODEL_NAME, "legacy") != expectedModelName

    fun sampleCount(): Int = prefs.getInt(KEY_SAMPLE_COUNT, 0)

    fun enrolledAtMillis(): Long = prefs.getLong(KEY_ENROLLED_AT, 0L)

    fun clearVoiceprint() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val FILE_NAME = "sawt_voiceprint_encrypted"
        private const val KEY_CENTROID = "centroid_vector"
        private const val KEY_TEMPLATES = "template_vectors"
        private const val KEY_MODEL_NAME = "model_name"
        private const val KEY_CALIBRATED_THRESHOLD = "calibrated_threshold"
        private const val KEY_SAMPLE_COUNT = "sample_count"
        private const val KEY_ENROLLED_AT = "enrolled_at"
    }
}
