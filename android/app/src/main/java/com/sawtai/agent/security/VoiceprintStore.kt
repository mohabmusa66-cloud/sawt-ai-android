package com.sawtai.agent.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Stores the user's voiceprint embedding encrypted locally using Android Keystore.
 * The voiceprint vector NEVER leaves the device.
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

    fun saveCentroid(centroid: FloatArray, sampleCount: Int) {
        val encoded = Json.encodeToString(centroid.toList())
        prefs.edit()
            .putString(KEY_CENTROID, encoded)
            .putInt(KEY_SAMPLE_COUNT, sampleCount)
            .putLong(KEY_ENROLLED_AT, System.currentTimeMillis())
            .apply()
    }

    fun loadCentroid(): FloatArray? {
        val raw = prefs.getString(KEY_CENTROID, null) ?: return null
        return runCatching {
            Json.decodeFromString<List<Float>>(raw).toFloatArray()
        }.getOrNull()
    }

    fun isEnrolled(): Boolean = loadCentroid() != null

    fun sampleCount(): Int = prefs.getInt(KEY_SAMPLE_COUNT, 0)

    fun enrolledAtMillis(): Long = prefs.getLong(KEY_ENROLLED_AT, 0L)

    fun clearVoiceprint() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val FILE_NAME = "sawt_voiceprint_encrypted"
        private const val KEY_CENTROID = "centroid_vector"
        private const val KEY_SAMPLE_COUNT = "sample_count"
        private const val KEY_ENROLLED_AT = "enrolled_at"
    }
}
