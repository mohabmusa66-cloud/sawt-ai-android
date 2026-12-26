package com.sawtai.agent.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlin.math.max

/**
 * Wraps Android's built-in SpeechRecognizer (ar-EG) for standalone on-device testing.
 * Always runs callbacks and SpeechRecognizer calls on the Main thread.
 */
class OnDeviceSpeechHelper(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(
        preferOffline: Boolean = false,
        onLevel: (Float) -> Unit,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        mainHandler.post {
            stopInternal()
            if (!isAvailable()) {
                onError("خدمة تحويل الصوت لنص مش متاحة على موبايلك — اكتبلي وأنا هنفّذ فوراً.")
                return@post
            }
            val sr = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = max(0f, ((rmsdB + 2f) / 12f)).coerceIn(0f, 1f)
                    onLevel(normalized)
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    stopInternal()
                    if (text.isNotBlank()) {
                        onResult(text)
                    } else {
                        onError("مسمعتكش كويس، جرب تقول تاني.")
                    }
                }

                override fun onError(error: Int) {
                    stopInternal()
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "مفهمتش الكلام أوي، جرب تتكلم أوضح شوية."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "مسمعتش صوت، دوس ع المايك وجرب تاني."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "النت فاصل — عشان تشتغل صوت أوفلاين نزّل حزمة العربية من إعدادات Google، أو اكتبلي دلوقتي وهرد عليك فوراً."
                        SpeechRecognizer.ERROR_AUDIO -> "حصلت مشكلة في المايك."
                        else -> "مقدرتش أسمعك دلوقتي ($error)."
                    }
                    onError(msg)
                }
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            sr.startListening(intent)
        }
    }

    fun stop() {
        mainHandler.post { stopInternal() }
    }

    private fun stopInternal() {
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}
