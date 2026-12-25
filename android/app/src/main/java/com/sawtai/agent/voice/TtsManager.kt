package com.sawtai.agent.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * TextToSpeech wrapper that explicitly hunts for an installed Egyptian Arabic (ar-EG) voice
 * and falls back gracefully to general Arabic with a warmer conversational rate/pitch.
 */
class TtsManager(context: Context) {
    private var ready = false
    private var usingEgyptianVoice = false
    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts
                if (engine != null) {
                    val egLocale = Locale("ar", "EG")
                    val res = engine.setLanguage(egLocale)
                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.setLanguage(Locale("ar"))
                    }
                    // Explicitly pick an ar-EG voice if available on the device
                    val voices = runCatching { engine.voices }.getOrNull().orEmpty()
                    val bestEgyptian = voices
                        .filter { it.locale.language.equals("ar", true) && it.locale.country.equals("EG", true) }
                        .minByOrNull { if (it.isNetworkConnectionRequired) 1 else 0 }
                    if (bestEgyptian != null) {
                        runCatching { engine.voice = bestEgyptian }
                        usingEgyptianVoice = true
                    } else {
                        val anyArabic = voices.firstOrNull { it.locale.language.equals("ar", true) }
                        if (anyArabic != null) runCatching { engine.voice = anyArabic }
                    }
                    engine.setSpeechRate(1.04f)
                    engine.setPitch(1.02f)
                    ready = true
                }
            }
        }
    }

    fun isEgyptianVoiceActive(): Boolean = usingEgyptianVoice

    fun speak(text: String) {
        if (!ready || text.isBlank()) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "sawt_reply_${System.currentTimeMillis()}")
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.shutdown()
        tts = null
        ready = false
    }
}
