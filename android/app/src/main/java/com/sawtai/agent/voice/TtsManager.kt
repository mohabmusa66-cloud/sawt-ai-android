package com.sawtai.agent.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

enum class VoiceStylePreset(val labelAr: String, val rate: Float, val pitch: Float) {
    SHABI_LIVELY("شعبي حيوي", 1.12f, 1.10f),
    RAYEQ_BALANCED("رايق ومتوازن", 1.03f, 1.06f),
    CALM_SOFT("هادي وناعم", 0.94f, 1.02f)
}

/**
 * TextToSpeech manager tuned for Layla with Egyptian colloquial speech formatting,
 * selectable voice tone presets, female ar-EG voice preference, and live speaking callback.
 */
class TtsManager(
    context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit = {},
    private val onSpeechCompleted: () -> Unit = {}
) {
    private var ready = false
    private var usingEgyptianVoice = false
    private var selectedVoiceLabel = "صوت عربي افتراضي"
    private var currentPreset: VoiceStylePreset = VoiceStylePreset.SHABI_LIVELY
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
                    applyPreset(currentPreset)
                    ready = true
                }
            }
        }
    }

    fun applyPreset(preset: VoiceStylePreset) {
        currentPreset = preset
        tts?.setSpeechRate(preset.rate)
        tts?.setPitch(preset.pitch)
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

    fun speak(text: String, verbatim: Boolean = false) {
        val shaped = EgyptianSpeechFormatter.formatForSpeech(text, colloquialize = !verbatim)
        if (!ready || shaped.isBlank()) {
            onSpeechCompleted()
            return
        }
        LaylaWakeService.pausedForActiveSession = true
        onSpeakingChanged(true)
        val uttId = "layla_reply_${System.currentTimeMillis()}"
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                onSpeakingChanged(true)
            }

            override fun onDone(utteranceId: String?) {
                LaylaWakeService.pausedForActiveSession = false
                onSpeakingChanged(false)
                onSpeechCompleted()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                LaylaWakeService.pausedForActiveSession = false
                onSpeakingChanged(false)
                onSpeechCompleted()
            }
        })
        tts?.speak(shaped, TextToSpeech.QUEUE_FLUSH, null, uttId)
    }

    fun testVoice() {
        speak("يا هلا بيك يا صاحبي! أنا ليلي، صوتي ده شعبي مصري وخلصانة بشياكة — قولي بقى عايز نظبّط إيه؟")
    }

    fun stop() {
        tts?.stop()
        LaylaWakeService.pausedForActiveSession = false
        onSpeakingChanged(false)
    }

    fun shutdown() {
        tts?.shutdown()
        tts = null
        ready = false
        LaylaWakeService.pausedForActiveSession = false
        onSpeakingChanged(false)
    }
}
