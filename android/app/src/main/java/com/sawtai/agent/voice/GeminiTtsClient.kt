package com.sawtai.agent.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Optional Gemini neural female voice client (BYOK — uses the user's own free Google AI Studio key).
 * Generates expressive, warm Cairo-Egyptian human female speech via gemini-3.8-flash-lite-tts
 * (with fallback to gemini-2.5-flash-preview-tts if needed) and plays PCM directly.
 */
class GeminiTtsClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var activeTrack: AudioTrack? = null

    fun stop() {
        runCatching {
            activeTrack?.stop()
            activeTrack?.release()
        }
        activeTrack = null
    }

    suspend fun speakEgyptianFemale(
        apiKey: String,
        text: String,
        voiceName: String = "Aoede"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanKey = apiKey.trim()
            if (cleanKey.isBlank()) error("No Gemini key")

            val prompt = "Say warmly, naturally, and cheerfully like a friendly young Egyptian woman speaking everyday casual Cairo Egyptian Arabic (not formal Arabic): $text"
            val payload = buildJsonObject {
                put(
                    "contents",
                    buildJsonArray {
                        add(buildJsonObject {
                            put(
                                "parts",
                                buildJsonArray {
                                    add(buildJsonObject { put("text", prompt) })
                                }
                            )
                        })
                    }
                )
                put(
                    "generationConfig",
                    buildJsonObject {
                        put("responseModalities", buildJsonArray { add(JsonPrimitive("AUDIO")) })
                        put(
                            "speechConfig",
                            buildJsonObject {
                                put(
                                    "voiceConfig",
                                    buildJsonObject {
                                        put("prebuiltVoiceConfig", buildJsonObject { put("voiceName", voiceName) })
                                    }
                                )
                            }
                        )
                    }
                )
            }.toString()

            var lastErr: Exception? = null
            var audioBytes: ByteArray? = null
            var sampleRate = 24000
            for (model in listOf("gemini-3.8-flash-lite-tts", "gemini-2.5-flash-preview-tts")) {
                try {
                    val req = Request.Builder()
                        .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$cleanKey")
                        .post(payload.toRequestBody(jsonMedia))
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                        val inlineData = root["candidates"]?.jsonArray?.firstOrNull()
                            ?.jsonObject?.get("content")?.jsonObject
                            ?.get("parts")?.jsonArray?.firstOrNull()
                            ?.jsonObject?.get("inlineData")?.jsonObject
                        val b64 = inlineData?.get("data")?.jsonPrimitive?.content
                            ?: error("No audio inlineData")
                        val mime = inlineData["mimeType"]?.jsonPrimitive?.content.orEmpty()
                        Regex("rate=(\\d+)").find(mime)?.groupValues?.get(1)?.toIntOrNull()?.let { r ->
                            if (r in 8000..48000) sampleRate = r
                        }
                        audioBytes = Base64.decode(b64, Base64.DEFAULT)
                    }
                    if (audioBytes != null && audioBytes!!.isNotEmpty()) break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastErr = e
                }
            }

            val pcm = audioBytes ?: throw (lastErr ?: IllegalStateException("Empty Gemini TTS audio"))
            playPcm(pcm, sampleRate)
            Result.success(Unit)
        } catch (e: CancellationException) {
            stop()
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun playPcm(pcmBytes: ByteArray, sampleRate: Int = 24000) {
        stop()
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(pcmBytes.size.coerceAtMost(48000))

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        activeTrack = track
        try {
            track.play()
            var offset = 0
            while (offset < pcmBytes.size && activeTrack === track) {
                val chunk = minOf(4096, pcmBytes.size - offset)
                val written = track.write(pcmBytes, offset, chunk)
                if (written <= 0) break
                offset += written
            }
            // Allow final buffered samples to finish playing
            val tailMs = ((pcmBytes.size.toLong() / 2L) * 1000L / sampleRate).coerceIn(100L, 400L)
            Thread.sleep(tailMs)
        } finally {
            runCatching {
                track.stop()
                track.release()
            }
            if (activeTrack === track) activeTrack = null
        }
    }
}
