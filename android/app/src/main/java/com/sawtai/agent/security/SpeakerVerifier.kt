package com.sawtai.agent.security

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pluggable interface for on-device speaker embedding extraction.
 *
 * Production hardening:
 * Replace [SpectralSpeakerExtractor] with a Sherpa-ONNX wrapper around a neural speaker model
 * such as ECAPA-TDNN or CAM++ (.onnx, ~10-25 MB) for strong real-world accuracy & noise robustness.
 */
interface SpeakerEmbeddingExtractor {
    val embeddingDimension: Int
    val modelName: String
    fun extract(pcm16: ShortArray, sampleRate: Int = 16000): FloatArray
}

/**
 * Zero-dependency pure-Kotlin acoustic speaker embedding extractor for MVP/testing.
 * Computes mean & std of log-energy filterbank bands + simple cepstral coefficients (DCT)
 * across voiced frames, returning an L2-normalized vector.
 *
 * NOTE: Not a substitute for a neural anti-spoofing + ECAPA-TDNN model in high-security production!
 * Always pair with [BiometricGate] for HIGH-risk actions (which [PolicyEngine] enforces).
 */
class SpectralSpeakerExtractor(
    private val numBands: Int = 20,
    private val numCepstra: Int = 16
) : SpeakerEmbeddingExtractor {
    override val embeddingDimension: Int = numCepstra * 2 + 2 // mean + std + pitch proxy + ZCR
    override val modelName: String = "local-spectral-mvp-v1"

    override fun extract(pcm16: ShortArray, sampleRate: Int): FloatArray {
        val frameSize = 512
        val hopSize = 256
        val minEnergy = 1e-5

        val frameVectors = mutableListOf<FloatArray>()
        val zcrValues = mutableListOf<Float>()
        val energyValues = mutableListOf<Float>()

        var offset = 0
        while (offset + frameSize <= pcm16.size) {
            val frame = DoubleArray(frameSize)
            var energy = 0.0
            var zeroCrossings = 0
            for (i in 0 until frameSize) {
                // Pre-emphasis + Hamming window
                val cur = pcm16[offset + i].toDouble() / 32768.0
                val prev = if (i > 0) pcm16[offset + i - 1].toDouble() / 32768.0 else cur
                val pre = cur - 0.97 * prev
                val window = 0.54 - 0.46 * cos(2.0 * PI * i / (frameSize - 1))
                frame[i] = pre * window
                energy += cur * cur
                if (i > 0 && ((pcm16[offset + i] >= 0) != (pcm16[offset + i - 1] >= 0))) {
                    zeroCrossings++
                }
            }
            val avgEnergy = energy / frameSize
            if (avgEnergy > minEnergy) {
                val bandEnergies = computeLogFilterbank(frame, sampleRate, numBands)
                val cepstra = dct(bandEnergies, numCepstra)
                frameVectors.add(cepstra)
                zcrValues.add(zeroCrossings.toFloat() / frameSize)
                energyValues.add(ln(avgEnergy + 1e-8).toFloat())
            }
            offset += hopSize
        }

        if (frameVectors.isEmpty()) {
            return FloatArray(embeddingDimension)
        }

        val out = FloatArray(embeddingDimension)
        val n = frameVectors.size.toFloat()

        // Mean of cepstral coefficients
        for (c in 0 until numCepstra) {
            var sum = 0.0
            for (vec in frameVectors) sum += vec[c]
            out[c] = (sum / n).toFloat()
        }
        // Standard deviation of cepstral coefficients
        for (c in 0 until numCepstra) {
            var sq = 0.0
            val mean = out[c]
            for (vec in frameVectors) {
                val d = vec[c] - mean
                sq += d * d
            }
            out[numCepstra + c] = sqrt(sq / n).toFloat()
        }
        // Normalized ZCR mean & energy variance proxy
        out[numCepstra * 2] = (zcrValues.average() * 4.0).toFloat()
        val eMean = energyValues.average()
        val eStd = sqrt(energyValues.map { (it - eMean) * (it - eMean) }.average())
        out[numCepstra * 2 + 1] = eStd.toFloat()

        return SpeakerVerifier.l2Normalize(out)
    }

    private fun computeLogFilterbank(frame: DoubleArray, sampleRate: Int, bands: Int): DoubleArray {
        val bins = frame.size / 2
        val result = DoubleArray(bands)
        val minFreq = 80.0
        val maxFreq = (sampleRate / 2.0).coerceAtMost(7600.0)
        val minMel = hzToMel(minFreq)
        val maxMel = hzToMel(maxFreq)

        val bandFreqs = DoubleArray(bands + 2) { i ->
            melToHz(minMel + (maxMel - minMel) * i / (bands + 1))
        }

        // Goertzel-free compact DFT power spectrum sampled on relevant bin centers
        val power = DoubleArray(bins)
        for (k in 1 until bins) {
            var re = 0.0
            var im = 0.0
            val step = 2.0 * PI * k / frame.size
            var i = 0
            while (i < frame.size) {
                val angle = step * i
                re += frame[i] * cos(angle)
                im -= frame[i] * sin(angle)
                i += 2 // 2x decimated inner sum for fast mobile runtime
            }
            power[k] = re * re + im * im
        }

        for (b in 0 until bands) {
            val fLow = bandFreqs[b]
            val fMid = bandFreqs[b + 1]
            val fHigh = bandFreqs[b + 2]
            var acc = 0.0
            for (k in 1 until bins) {
                val freq = k.toDouble() * sampleRate / frame.size
                val weight = when {
                    freq in fLow..fMid -> (freq - fLow) / (fMid - fLow + 1e-6)
                    freq in fMid..fHigh -> (fHigh - freq) / (fHigh - fMid + 1e-6)
                    else -> 0.0
                }
                if (weight > 0.0) acc += power[k] * weight
            }
            result[b] = ln(acc + 1e-8)
        }
        return result
    }

    private fun dct(input: DoubleArray, count: Int): FloatArray {
        val out = FloatArray(count)
        for (k in 0 until count) {
            var sum = 0.0
            for (n in input.indices) {
                sum += input[n] * cos(PI * k * (2 * n + 1) / (2.0 * input.size))
            }
            out[k] = sum.toFloat()
        }
        return out
    }

    private fun hzToMel(hz: Double): Double = 2595.0 * ln(1.0 + hz / 700.0) / ln(10.0)
    private fun melToHz(mel: Double): Double = 700.0 * (10.0.pow(mel / 2595.0) - 1.0)
}

data class VerificationResult(
    val verified: Boolean,
    val score: Float,
    val threshold: Float,
    val modelName: String
)

class SpeakerVerifier(
    private val extractor: SpeakerEmbeddingExtractor = SpectralSpeakerExtractor(),
    private val defaultThreshold: Float = 0.78f
) {
    val modelName: String get() = extractor.modelName

    fun createEnrollmentCentroid(samples: List<ShortArray>, sampleRate: Int = 16000): FloatArray {
        require(samples.isNotEmpty()) { "At least one voice sample is required." }
        val embeddings = samples.map { extractor.extract(it, sampleRate) }
        val dim = extractor.embeddingDimension
        val centroid = FloatArray(dim)
        for (emb in embeddings) {
            for (i in 0 until dim) centroid[i] += emb[i]
        }
        for (i in 0 until dim) centroid[i] /= embeddings.size.toFloat()
        return l2Normalize(centroid)
    }

    fun verify(
        candidatePcm: ShortArray,
        enrolledCentroid: FloatArray,
        threshold: Float = defaultThreshold,
        sampleRate: Int = 16000
    ): VerificationResult {
        val candidate = extractor.extract(candidatePcm, sampleRate)
        val score = cosineSimilarity(candidate, enrolledCentroid)
        return VerificationResult(
            verified = score >= threshold,
            score = score,
            threshold = threshold,
            modelName = extractor.modelName
        )
    }

    companion object {
        fun l2Normalize(vec: FloatArray): FloatArray {
            var sumSq = 0.0
            for (v in vec) sumSq += v * v
            val norm = sqrt(sumSq).toFloat()
            if (norm < 1e-8f) return vec.copyOf()
            return FloatArray(vec.size) { i -> vec[i] / norm }
        }

        fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
            if (a.size != b.size || a.isEmpty()) return 0f
            var dot = 0.0
            var normA = 0.0
            var normB = 0.0
            for (i in a.indices) {
                dot += a[i] * b[i]
                normA += a[i] * a[i]
                normB += b[i] * b[i]
            }
            val denom = sqrt(normA) * sqrt(normB)
            return if (denom < 1e-8) 0f else (dot / denom).toFloat().coerceIn(-1f, 1f)
        }
    }
}
