package com.sawtai.agent.voice

data class WakeWordMatch(
    val matched: Boolean,
    val commandAfterWake: String
)

/**
 * Matches Layla wake-word variants (handling Android STT spellings: ليلي / ليلى / ليلا / layla)
 * and extracts any trailing one-shot command spoken right after the wake phrase.
 */
object LaylaWakeWords {
    private val WAKE_PREFIX_REGEX = Regex(
        pattern = "^(?:يا\\s+|هيلو\\s+|هاي\\s+|ألو\\s+|الو\\s+|بقولك\\s+(?:يا\\s+)?|hey\\s+|hi\\s+|hello\\s+|ok\\s+)?(?:ليلي|ليلى|ليلا|لَيلى|لَيلي|layla|leila|laila|layli)(?:[\\s,،.:!?-]+(.*))?$",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val WAKE_ANYWHERE_REGEX = Regex(
        pattern = "(?:يا\\s+)?(?:ليلي|ليلى|ليلا|layla|leila|laila)(?:[\\s,،.:!?-]+(.*))?$",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    fun match(rawTranscript: String): WakeWordMatch {
        val text = rawTranscript.trim()
        if (text.isBlank()) return WakeWordMatch(false, "")

        val prefixMatch = WAKE_PREFIX_REGEX.find(text)
        if (prefixMatch != null) {
            return WakeWordMatch(true, prefixMatch.groupValues.getOrNull(1)?.trim().orEmpty())
        }

        val anywhere = WAKE_ANYWHERE_REGEX.find(text)
        if (anywhere != null) {
            return WakeWordMatch(true, anywhere.groupValues.getOrNull(1)?.trim().orEmpty())
        }

        return WakeWordMatch(false, "")
    }

    /**
     * Strips leading wake word inside the app so "يا ليلي اتصل بماما" parses as "اتصل بماما".
     * Returns the original text if it does NOT start with a wake word or has nothing after it.
     */
    fun stripLeadingWakeWord(rawTranscript: String): String {
        val text = rawTranscript.trim()
        val m = WAKE_PREFIX_REGEX.find(text) ?: return text
        val after = m.groupValues.getOrNull(1)?.trim().orEmpty()
        return if (after.isNotBlank()) after else text
    }
}
