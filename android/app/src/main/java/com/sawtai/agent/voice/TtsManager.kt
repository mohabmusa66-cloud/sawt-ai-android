package com.sawtai.agent.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

enum class VoiceStylePreset(val labelAr: String, val rate: Float, val pitch: Float) {
    NATURAL_GEMINI("طبيعي زي جيمناي", 0.99f, 1.03f),
    SHABI_LIVELY("مصري حيوي", 1.04f, 1.06f),
    CALM_SOFT("هادي وناعم", 0.92f, 1.00f)
}

data class ArabicVoiceOption(
    val id: String,
    val label: String,
    val isEgyptian: Boolean,
    val isOffline: Boolean
)

/**
 * Dual-engine TTS manager for Layla:
 * 1. If the user adds their free Google AI Studio key, speaks using real Gemini neural female
 *    voice (Aoede / Kore / Leda / Zephyr) in natural Cairo Egyptian style!
 * 2. Otherwise (or offline), uses the exact Arabic voice the user picked from their phone's
 *    installed voices — NO blind guessing that accidentally chooses a male voice!
 */
class TtsManager(
    context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit = {},
    private val onSpeechCompleted: () -> Unit = {},
    private val onReady: () -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val geminiTts = GeminiTtsClient()
    private var geminiJob: Job? = null

    private var ready = false
    private var usingEgyptianVoice = false
    private var selectedVoiceId: String = ""
    private var selectedVoiceLabel = "صوت عربي افتراضي"
    private var currentPreset: VoiceStylePreset = VoiceStylePreset.NATURAL_GEMINI
    private var geminiApiKey: String = ""
    private var geminiVoiceName: String = "Aoede"
    private var tts: TextToSpeech? = null
    private var cachedVoices: List<Voice> = emptyList()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                val egLocale = Locale("ar", "EG")
                val res = engine.setLanguage(egLocale)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale("ar"))
                }
                cachedVoices = runCatching { engine.voices }
                    .getOrNull()
                    ?.filter { it.locale.language.equals("ar", true) }
                    ?.sortedWith(
                        compareByDescending<Voice> { it.locale.country.equals("EG", true) }
                            .thenByDescending { it.quality }
                            .thenByDescending {
                                val n = it.name.lowercase()
                                listOf("female", "woman", "salma", "layla", "ard", "arf", "efb", "egl").any { h -> h in n }
                            }
                    )
                    .orEmpty()

                if (selectedVoiceId.isNotBlank()) {
                    applyVoiceById(selectedVoiceId)
                } else {
                    pickBestDefaultVoice()
                }
                applyPreset(currentPreset)
                ready = true
                onReady()
            }
        }
    }

    fun configureGemini(apiKey: String, voiceName: String) {
        geminiApiKey = apiKey.trim()
        geminiVoiceName = voiceName.ifBlank { "Aoede" }
    }

    fun listArabicVoices(): List<ArabicVoiceOption> {
        val raw = cachedVoices.ifEmpty {
            runCatching { tts?.voices?.filter { it.locale.language.equals("ar", true) } }.getOrNull().orEmpty()
        }
        return raw.mapIndexed { idx, v ->
            val country = if (v.locale.country.equals("EG", true)) "مصر" else v.locale.displayCountry.ifBlank { "عربي" }
            val net = if (v.isNetworkConnectionRequired) "أونلاين" else "أوفلاين"
            val shortCode = v.name.substringAfterLast("-x-").substringBefore("-").uppercase()
            ArabicVoiceOption(
                id = v.name,
                label = "صوت ${idx + 1} • $country ($shortCode) • $net",
                isEgyptian = v.locale.country.equals("EG", true),
                isOffline = !v.isNetworkConnectionRequired
            )
        }
    }

    fun applyVoiceById(voiceId: String): Boolean {
        selectedVoiceId = voiceId
        val engine = tts ?: return false
        if (voiceId.isBlank()) return false
        val target = cachedVoices.firstOrNull { it.name == voiceId }
            ?: runCatching { engine.voices?.firstOrNull { it.name == voiceId } }.getOrNull()
            ?: return false
        return runCatching {
            engine.voice = target
            usingEgyptianVoice = target.locale.country.equals("EG", true)
            selectedVoiceLabel = target.name
            true
        }.getOrDefault(false)
    }

    fun applyPreset(preset: VoiceStylePreset) {
        currentPreset = preset
        tts?.setSpeechRate(preset.rate)
        tts?.setPitch(preset.pitch)
    }

    private fun pickBestDefaultVoice() {
        val engine = tts ?: return
        val best = cachedVoices.maxByOrNull { v ->
            var score = 0
            if (v.locale.country.equals("EG", true)) score += 100
            if (!v.isNetworkConnectionRequired) score += 20
            val n = v.name.lowercase()
            if (listOf("female", "woman", "salma", "layla", "ard", "arf", "efb", "egl").any { it in n }) score += 15
            if (v.quality >= Voice.QUALITY_HIGH) score += 10
            score
        }
        if (best != null) {
            runCatching { engine.voice = best }
            usingEgyptianVoice = best.locale.country.equals("EG", true)
            selectedVoiceLabel = best.name
        }
    }

    fun isEgyptianVoiceActive(): Boolean = usingEgyptianVoice || geminiApiKey.isNotBlank()
    fun currentVoiceLabel(): String = if (geminiApiKey.isNotBlank()) "Gemini Neural ($geminiVoiceName)" else selectedVoiceLabel

    fun speak(text: String, verbatim: Boolean = false, allowGemini: Boolean = true) {
        val shaped = EgyptianSpeechFormatter.formatForSpeech(text, colloquialize = !verbatim)
        if (shaped.isBlank()) {
            onSpeechCompleted()
            return
        }
        stop()
        LaylaWakeService.pausedForActiveSession = true
        onSpeakingChanged(true)

        if (allowGemini && geminiApiKey.isNotBlank()) {
            geminiJob = scope.launch {
                val res = geminiTts.speakEgyptianFemale(geminiApiKey, shaped, geminiVoiceName)
                if (res.isSuccess) {
                    LaylaWakeService.pausedForActiveSession = false
                    onSpeakingChanged(false)
                    onSpeechCompleted()
                } else {
                    // Seamless fallback to local selected Android voice if Gemini key fails / offline
                    speakLocal(shaped)
                }
            }
            return
        }
        speakLocal(shaped)
    }

    private fun speakLocal(shaped: String) {
        if (!ready) {
            LaylaWakeService.pausedForActiveSession = false
            onSpeakingChanged(false)
            onSpeechCompleted()
            return
        }
        val uttId = "layla_reply_${System.currentTimeMillis()}"
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = onSpeakingChanged(true)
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

    fun testVoice(previewLocalOnly: Boolean = false) {
        speak(
            "أهلاً بيك يا صاحبي! أنا ليلي، بتكلم معاك عادي خالص وبهدوء — قولي بقى عايز نظبّط إيه سوا؟",
            allowGemini = !previewLocalOnly
        )
    }

    fun stop() {
        geminiJob?.cancel()
        geminiJob = null
        geminiTts.stop()
        tts?.stop()
        LaylaWakeService.pausedForActiveSession = false
        onSpeakingChanged(false)
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
        ready = false
    }
}
