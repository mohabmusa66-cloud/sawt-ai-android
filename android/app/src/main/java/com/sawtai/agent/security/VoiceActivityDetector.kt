package com.sawtai.agent.security

import kotlin.math.sqrt

/**
 * Lightweight local Voice Activity Detector (RMS energy) used before speaker verification
 * to ignore silence and avoid sending empty audio clips to the backend.
 */
object VoiceActivityDetector {
    fun hasSpeech(
        pcm16: ShortArray,
        minRmsThreshold: Double = 450.0,
        minActiveFrameRatio: Double = 0.08,
        frameSize: Int = 320 // 20ms at 16kHz
    ): Boolean {
        if (pcm16.size < frameSize * 5) return false
        var activeFrames = 0
        var totalFrames = 0
        var idx = 0
        while (idx + frameSize <= pcm16.size) {
            var sumSq = 0.0
            for (i in 0 until frameSize) {
                val sample = pcm16[idx + i].toDouble()
                sumSq += sample * sample
            }
            val rms = sqrt(sumSq / frameSize)
            if (rms >= minRmsThreshold) activeFrames++
            totalFrames++
            idx += frameSize
        }
        return totalFrames > 0 && (activeFrames.toDouble() / totalFrames) >= minActiveFrameRatio
    }

    fun normalizedRms(pcm16: ShortArray): Float {
        if (pcm16.isEmpty()) return 0f
        var sumSq = 0.0
        for (sample in pcm16) {
            val v = sample.toDouble() / Short.MAX_VALUE
            sumSq += v * v
        }
        return sqrt(sumSq / pcm16.size).toFloat().coerceIn(0f, 1f)
    }
}
