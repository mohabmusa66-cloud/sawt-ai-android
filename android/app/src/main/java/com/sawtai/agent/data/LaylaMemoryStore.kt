package com.sawtai.agent.data

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persistent personal memory so Layla remembers her friend (name, likes, habits, notes)
 * locally on the device across restarts.
 */
class LaylaMemoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("layla_friend_memory", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    var userName: String
        get() = prefs.getString(KEY_USER_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_USER_NAME, value.trim().take(40)).apply()

    fun loadFacts(): List<String> {
        val raw = prefs.getString(KEY_FACTS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    fun learnFact(fact: String): List<String> {
        val clean = fact.trim().take(120)
        if (clean.isBlank()) return loadFacts()
        val updated = (listOf(clean) + loadFacts().filterNot { it.equals(clean, ignoreCase = true) }).take(40)
        prefs.edit().putString(KEY_FACTS, json.encodeToString(updated)).apply()
        return updated
    }

    fun forgetFact(fact: String): List<String> {
        val updated = loadFacts().filterNot { it == fact }
        prefs.edit().putString(KEY_FACTS, json.encodeToString(updated)).apply()
        return updated
    }

    fun buildFriendContext(): String = buildFriendContext(userName, loadFacts())

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_FACTS = "learned_facts_json"

        fun buildFriendContext(name: String, facts: List<String>): String {
            val parts = mutableListOf<String>()
            if (name.isNotBlank()) parts.add("اسم صاحبك: $name.")
            if (facts.isNotEmpty()) parts.add("حاجات تعرفيها عنه: ${facts.take(12).joinToString("؛ ")}.")
            return parts.joinToString(" ")
        }
    }
}
