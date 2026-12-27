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
    NATURAL_GPT("طبيعي وهادي", 0.99f, 1.03f),
    SHABI_LIVELY("مصري حيوي", 1.04f, 1.06f),
    CALM_SOFT("ناعم ومريح", 0.92f, 1.00f)
}

data class ArabicVoiceOption(
    val id: String,
    val label: String,
    val isEgyptian: Boolean,
    val isOffline: Boolean
)

/**
 * Multi-tier TTS manager for Layla:
 * 1. Open-source VoiceTut-TTS native Cairo Egyptian voice (default: "Hanan" / حنان) when enabled & online.
 * 2. OpenAI GPT neural voice (`gpt-4o-mini-tts`) if user added an OpenAI key and VoiceTut is off or unavailable.
 * 3. Instant on-device Android Arabic voice picked by the user (always available offline!).
 */
class TtsManager(
    context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit = {},
    private val onSpeechCompleted: () -> Unit = {},
    private val onReady: () -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val voiceTut = VoiceTutClient(context.applicationContext)
    private val openAiTts = OpenAiTtsClient()
    private var cloudTtsJob: Job? = null

    private var ready = false
    private var usingEgyptianVoice = false
    private var selectedVoiceId: String = ""
    private var selectedVoiceLabel = "صوت عربي افتراضي"
    private var currentPreset: VoiceStylePreset = VoiceStylePreset.NATURAL_GPT
    private var voiceTutEnabled: Boolean = true
    private var voiceTutSpeaker: String = VoiceTutClient.DEFAULT_SPEAKER
    private var hfToken: String = ""
    private var voiceTutUrl: String = ""
    private var openAiApiKey: String = ""
    private var openAiVoiceName: String = "nova"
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

    fun configureVoiceTut(enabled: Boolean, speaker: String, hfToken: String, customUrl: String) {
        voiceTutEnabled = enabled
        voiceTutSpeaker = speaker.trim().ifBlank { VoiceTutClient.DEFAULT_SPEAKER }
        this.hfToken = hfToken.trim()
        this.voiceTutUrl = customUrl.trim()
    }

    fun configureOpenAi(apiKey: String, voiceName: String) {
        openAiApiKey = apiKey.trim()
        openAiVoiceName = voiceName.ifBlank { "nova" }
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
            if (v.quality >= Voice.QUALITY_HIGH) score += 25
            val n = v.name.lowercase()
            if (listOf("female", "woman", "salma", "layla", "ard", "arf", "efb", "egl").any { it in n }) score += 15
            score
        }
        if (best != null) {
            runCatching { engine.voice = best }
            usingEgyptianVoice = best.locale.country.equals("EG", true)
            selectedVoiceLabel = best.name
        }
    }

    fun isEgyptianVoiceActive(): Boolean = voiceTutEnabled || usingEgyptianVoice || openAiApiKey.isNotBlank()

    fun currentVoiceLabel(): String = when {
        voiceTutEnabled -> "صوت حنان/المصري • VoiceTut ($voiceTutSpeaker)"
        openAiApiKey.isNotBlank() -> "GPT Neural ($openAiVoiceName)"
        else -> selectedVoiceLabel
    }

    fun speak(text: String, verbatim: Boolean = false, allowCloud: Boolean = true) {
        val shaped = EgyptianSpeechFormatter.formatForSpeech(text, colloquialize = !verbatim)
        if (shaped.isBlank()) {
            onSpeechCompleted()
            return
        }
        stop()
        LaylaWakeService.pausedForActiveSession = true
        onSpeakingChanged(true)

        if (allowCloud && (voiceTutEnabled || openAiApiKey.isNotBlank())) {
            cloudTtsJob = scope.launch {
                if (voiceTutEnabled) {
                    val vtRes = voiceTut.speakEgyptian(
                        text = shaped,
                        speaker = voiceTutSpeaker,
                        hfToken = hfToken,
                        customBaseUrl = voiceTutUrl
                    )
                    if (vtRes.isSuccess) {
                        LaylaWakeService.pausedForActiveSession = false
                        onSpeakingChanged(false)
                        onSpeechCompleted()
                        return@launch
                    }
                }
                if (openAiApiKey.isNotBlank()) {
                    val gptRes = openAiTts.speakEgyptianFemale(openAiApiKey, shaped, openAiVoiceName)
                    if (gptRes.isSuccess) {
                        LaylaWakeService.pausedForActiveSession = false
                        onSpeakingChanged(false)
                        onSpeechCompleted()
                        return@launch
                    }
                }
                speakLocal(shaped)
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
            "أهلاً بيك يا صاحبي! أنا ليلي بصوت حنان المصري الطبيعي، قولي تحب نعمل إيه النهاردة؟",
            allowCloud = !previewLocalOnly
        )
    }

    fun stop() {
        cloudTtsJob?.cancel()
        cloudTtsJob = null
        voiceTut.stop()
        openAiTts.stop()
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
