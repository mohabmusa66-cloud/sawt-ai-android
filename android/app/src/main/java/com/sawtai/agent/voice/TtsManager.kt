package com.sawtai.agent.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

/**
 * TextToSpeech manager tuned for Layla: prefers a local female Egyptian Arabic (ar-EG) voice
 * if installed on the device, with warm natural rate & pitch.
 */
class TtsManager(context: Context) {
    private var ready = false
    private var usingEgyptianVoice = false
    private var selectedVoiceLabel = "صوت عربي افتراضي"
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
                    val voices = runCatching { engine.voices }.getOrNull().orEmpty()
                    val best = pickBestEgyptianVoice(voices)
                    if (best != null) {
                        runCatching { engine.voice = best }
                        usingEgyptianVoice = best.locale.country.equals("EG", true)
                        selectedVoiceLabel = "${best.locale.displayName} (${if (best.isNetworkConnectionRequired) "أونلاين" else "أوفلاين"})"
                    }
                    engine.setSpeechRate(1.03f)
                    engine.setPitch(1.06f)
                    ready = true
                }
            }
        }
    }

    private fun pickBestEgyptianVoice(voices: Set<Voice>): Voice? {
        val arabicVoices = voices.filter { it.locale.language.equals("ar", true) }
        if (arabicVoices.isEmpty()) return null
        return arabicVoices.maxByOrNull { v ->
            var score = 0
            if (v.locale.country.equals("EG", true)) score += 100
            if (!v.isNetworkConnectionRequired) score += 20
            val name = v.name.lowercase()
            if (listOf("female", "woman", "salma", "layla", "ard", "arf", "efb", "eg-").any { it in name }) score += 15
            if (v.quality >= Voice.QUALITY_HIGH) score += 10
            score
        }
    }

    fun isEgyptianVoiceActive(): Boolean = usingEgyptianVoice
    fun currentVoiceLabel(): String = selectedVoiceLabel

    fun speak(text: String) {
        if (!ready || text.isBlank()) return
        LaylaWakeService.pausedForActiveSession = true
        val uttId = "layla_reply_${System.currentTimeMillis()}"
        tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                LaylaWakeService.pausedForActiveSession = false
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                LaylaWakeService.pausedForActiveSession = false
            }
        })
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, uttId)
    }

    fun testVoice() {
        speak("أهلاً بيك! أنا ليلي، مساعدتك الشخصية، قولّي أعملك إيه دلوقتي؟")
    }

    fun stop() {
        tts?.stop()
        LaylaWakeService.pausedForActiveSession = false
    }

    fun shutdown() {
        tts?.shutdown()
        tts = null
        ready = false
        LaylaWakeService.pausedForActiveSession = false
    }
}
