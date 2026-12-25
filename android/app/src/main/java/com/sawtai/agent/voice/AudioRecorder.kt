package com.sawtai.agent.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Records mono 16kHz PCM16 audio with coroutine cancellation support and automatic
 * trailing-silence endpointing so users don't wait out a fixed timer after finishing.
 */
class AudioRecorder(
    private val sampleRate: Int = 16000
) {
    @SuppressLint("MissingPermission")
    suspend fun recordForMillis(
        durationMs: Long = 5500L,
        autoStopOnSilence: Boolean = true,
        silenceRmsThreshold: Float = 0.020f,
        trailingSilenceMs: Long = 1100L,
        onLevel: (Float) -> Unit = {}
    ): ShortArray = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        )

        val maxSamples = (sampleRate * durationMs / 1000L).toInt()
        val trailingSilenceSamples = (sampleRate * trailingSilenceMs / 1000L).toInt()
        val minSpeechSamplesBeforeStop = (sampleRate * 0.6).toInt()
        val output = ShortArray(maxSamples)
        var written = 0
        var speechDetected = false
        var silentSamplesSinceSpeech = 0
        val buffer = ShortArray(1024)

        try {
            record.startRecording()
            while (currentCoroutineContext().isActive && written < maxSamples) {
                val read = record.read(buffer, 0, buffer.size)
                if (read > 0) {
                    val toCopy = minOf(read, maxSamples - written)
                    System.arraycopy(buffer, 0, output, written, toCopy)
                    written += toCopy

                    var sum = 0.0
                    for (i in 0 until read) {
                        val n = buffer[i].toDouble() / Short.MAX_VALUE
                        sum += n * n
                    }
                    val rms = sqrt(sum / read).toFloat().coerceIn(0f, 1f)
                    onLevel(rms)

                    if (rms >= silenceRmsThreshold) {
                        speechDetected = true
                        silentSamplesSinceSpeech = 0
                    } else if (speechDetected) {
                        silentSamplesSinceSpeech += toCopy
                        if (autoStopOnSilence &&
                            written >= minSpeechSamplesBeforeStop &&
                            silentSamplesSinceSpeech >= trailingSilenceSamples
                        ) {
                            break
                        }
                    }
                }
            }
        } finally {
            runCatching { record.stop() }
            runCatching { record.release() }
        }
        if (written == maxSamples) output else output.copyOf(written)
    }

    companion object {
        fun encodeWav(pcm16: ShortArray, sampleRate: Int = 16000): ByteArray {
            val dataSize = pcm16.size * 2
            val out = ByteArrayOutputStream(44 + dataSize)
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII))
            header.putInt(36 + dataSize)
            header.put("WAVE".toByteArray(Charsets.US_ASCII))
            header.put("fmt ".toByteArray(Charsets.US_ASCII))
            header.putInt(16)
            header.putShort(1)
            header.putShort(1)
            header.putInt(sampleRate)
            header.putInt(sampleRate * 2)
            header.putShort(2)
            header.putShort(16)
            header.put("data".toByteArray(Charsets.US_ASCII))
            header.putInt(dataSize)
            out.write(header.array())

            val pcmBuf = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
            for (s in pcm16) pcmBuf.putShort(s)
            out.write(pcmBuf.array())
            return out.toByteArray()
        }
    }
}
