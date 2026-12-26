package com.sawtai.agent.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * OpenAI GPT neural female voice client (BYOK — uses the user's own OpenAI API key).
 * Calls `gpt-4o-mini-tts` (with fallback to `tts-1`) requesting 24kHz raw PCM with
 * Cairo Egyptian female voice instructions and streams directly into AudioTrack.
 */
class OpenAiTtsClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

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
        voiceName: String = "nova"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanKey = apiKey.trim()
            if (cleanKey.isBlank()) error("No OpenAI key")

            val voice = voiceName.trim().ifBlank { "nova" }
            val instructions =
                "Speak warmly, naturally, and concisely like a friendly young Egyptian woman speaking everyday casual Cairo Egyptian Arabic (not formal Fusha Arabic)."

            var lastErr: Exception? = null
            var audioBytes: ByteArray? = null

            for (model in listOf("gpt-4o-mini-tts", "tts-1")) {
                try {
                    val payload = buildJsonObject {
                        put("model", model)
                        put("input", text)
                        put("voice", voice)
                        put("response_format", "pcm")
                        if (model == "gpt-4o-mini-tts") {
                            put("instructions", instructions)
                        }
                    }.toString()

                    val req = Request.Builder()
                        .url("https://api.openai.com/v1/audio/speech")
                        .header("Authorization", "Bearer $cleanKey")
                        .post(payload.toRequestBody(jsonMedia))
                        .build()

                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        val bytes = resp.body?.bytes() ?: error("Empty GPT audio body")
                        if (bytes.isEmpty()) error("Empty GPT audio bytes")
                        audioBytes = bytes
                    }
                    if (audioBytes != null) break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastErr = e
                }
            }

            val pcm = audioBytes ?: throw (lastErr ?: IllegalStateException("Empty GPT TTS audio"))
            playPcm24k(pcm)
            Result.success(Unit)
        } catch (e: CancellationException) {
            stop()
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun playPcm24k(pcmBytes: ByteArray) {
        stop()
        val sampleRate = 24000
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
