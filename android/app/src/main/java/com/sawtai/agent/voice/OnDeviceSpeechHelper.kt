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
        onLevel: (Float) -> Unit,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        mainHandler.post {
            stopInternal()
            if (!isAvailable()) {
                onError("خدمة التعرف على الصوت غير متاحة على هذا الجهاز — يمكنك كتابة الأمر نصياً.")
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
                        onError("مفيش كلام واضح، جرب مرة تانية.")
                    }
                }

                override fun onError(error: Int) {
                    stopInternal()
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "مفهمتش الكلام، جرب تتكلم أوضح."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "لم أسمع صوتاً، اضغط وجرب مرة تانية."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "التعرف على الصوت يحتاج إنترنت على هذا الجهاز (أو اكتب الأمر نصياً)."
                        SpeechRecognizer.ERROR_AUDIO -> "حدث خطأ في الميكروفون."
                        else -> "تعذر التعرف على الصوت ($error)."
                    }
                    onError(msg)
                }
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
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
