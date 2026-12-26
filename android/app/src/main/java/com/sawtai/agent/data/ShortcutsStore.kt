package com.sawtai.agent.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class CustomShortcut(
    val id: String,
    val triggerPhrase: String,
    val targetCommand: String
)

/**
 * Lets the user teach Layla custom Egyptian phrases mapped to real commands.
 * Example: "رايح الشغل" -> "افتح الخرائط لـ مدينة نصر وولّي الصوت على 80"
 */
class ShortcutsStore(context: Context) {
    private val prefs = context.getSharedPreferences("layla_custom_shortcuts", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun loadAll(): List<CustomShortcut> {
        val raw = prefs.getString(KEY_SHORTCUTS, null) ?: return defaultShortcuts()
        return runCatching {
            json.decodeFromString<List<CustomShortcut>>(raw)
        }.getOrElse { defaultShortcuts() }
    }

    fun add(trigger: String, command: String): List<CustomShortcut> {
        val cleanTrigger = trigger.trim()
        val cleanCommand = command.trim()
        if (cleanTrigger.isBlank() || cleanCommand.isBlank()) return loadAll()
        val updated = (listOf(
            CustomShortcut(
                id = "sc_${System.currentTimeMillis()}",
                triggerPhrase = cleanTrigger,
                targetCommand = cleanCommand
            )
        ) + loadAll().filterNot { it.triggerPhrase.equals(cleanTrigger, ignoreCase = true) }).take(30)
        save(updated)
        return updated
    }

    fun remove(id: String): List<CustomShortcut> {
        val updated = loadAll().filterNot { it.id == id }
        save(updated)
        return updated
    }

    fun match(input: String): String? {
        val clean = input.trim().lowercase()
        if (clean.isBlank()) return null
        return loadAll().firstOrNull { sc ->
            val t = sc.triggerPhrase.trim().lowercase()
            clean == t || clean.contains(t)
        }?.targetCommand
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun save(list: List<CustomShortcut>) {
        prefs.edit().putString(KEY_SHORTCUTS, json.encodeToString(list)).apply()
    }

    private fun defaultShortcuts(): List<CustomShortcut> = listOf(
        CustomShortcut("sc_sleep", "داخل أنام", "اعمل الموبايل صامت واضبط منبه الساعة 7 الصبح"),
        CustomShortcut("sc_morning", "صحيت يا ليلي", "فك الصامت وقولي الساعة كام والبطارية كام")
    )

    companion object {
        private const val KEY_SHORTCUTS = "shortcuts_json"
    }
}
