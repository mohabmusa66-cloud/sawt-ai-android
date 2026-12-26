package com.sawtai.agent.voice

/**
 * Formats text before passing it to Android TTS so Layla sounds naturally Egyptian/Sha'bi
 * instead of reading robotic symbols, markdown, English tech acronyms, or stiff Fusha words.
 *
 * Uses Unicode-aware Arabic word boundaries so combining marks (e.g., tanween on حسناً/الآن)
 * match reliably in JVM/Android Regex engines.
 */
object EgyptianSpeechFormatter {
    private fun arWord(pattern: String): Regex =
        Regex("(?<![\\p{L}\\p{M}\\p{N}])(?:$pattern)(?![\\p{L}\\p{M}\\p{N}])")

    private val fushaToEgyptian: List<Pair<Regex, String>> = listOf(
        arWord("ماذا") to "إيه",
        arWord("لماذا") to "ليه",
        arWord("كيف") to "إزاي",
        arWord("أين") to "فين",
        arWord("متى") to "إمتى",
        arWord("الآن") to "دلوقتي",
        arWord("غداً|غدا") to "بكرة",
        arWord("حسناً|حسنا") to "تمام",
        arWord("نعم") to "أيوه",
        arWord("لا أستطيع") to "مش هقدر",
        arWord("لم أجد") to "مش لاقية",
        arWord("لا يوجد") to "مفيش",
        arWord("كثيراً|كثيرا") to "كتير",
        arWord("جداً|جدا") to "أوي",
        arWord("سوف") to "هـ",
        arWord("أريد") to "عايزة",
        arWord("تريد") to "عايز",
        arWord("بالتأكيد") to "أكيد",
        arWord("من فضلك") to "لو سمحت",
        arWord("عذراً|عذرا") to "معلش",
        arWord("شكراً جزيلاً|شكرا جزيلا") to "شكراً جداً"
    )

    private val abbreviations: List<Pair<Regex, String>> = listOf(
        Regex("\\bWhatsApp\\b", RegexOption.IGNORE_CASE) to "واتس",
        Regex("\\bYouTube\\b", RegexOption.IGNORE_CASE) to "يوتيوب",
        Regex("\\bWi-?Fi\\b", RegexOption.IGNORE_CASE) to "واي فاي",
        Regex("\\bSMS\\b", RegexOption.IGNORE_CASE) to "رسالة عادية",
        Regex("\\bDND\\b", RegexOption.IGNORE_CASE) to "عدم الإزعاج",
        Regex("\\bTTS\\b", RegexOption.IGNORE_CASE) to "الصوت",
        Regex("\\bGPS\\b", RegexOption.IGNORE_CASE) to "الموقع",
        Regex("\\bAI\\b") to "ذكاء صناعي",
        Regex("\\bOK\\b", RegexOption.IGNORE_CASE) to "تمام",
        Regex("%") to " في المية ",
        Regex("&") to " و "
    )

    private val cleanupRegex = Regex("[*_`~#\\[\\]<>|•✓✗⚠️]+")
    private val emojiRegex = Regex("[\\p{So}\\p{Cn}]")

    fun formatForSpeech(rawText: String, colloquialize: Boolean = true): String {
        var text = rawText
            .replace(cleanupRegex, " ")
            .replace(emojiRegex, " ")
            .replace("«", " ")
            .replace("»", " ")
            .replace("•", "، ")

        for ((pat, replacement) in abbreviations) {
            text = pat.replace(text, replacement)
        }
        if (colloquialize) {
            for ((pat, replacement) in fushaToEgyptian) {
                text = pat.replace(text, replacement)
            }
        }
        text = text.replace(Regex("هـ\\s+"), "ه")
            .replace(Regex("\\s+"), " ")
            .trim()
        return text
    }
}
