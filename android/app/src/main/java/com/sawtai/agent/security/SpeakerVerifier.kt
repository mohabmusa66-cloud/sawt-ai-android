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
 * Production hardening note:
 * For banking-grade anti-spoofing, drop in a Sherpa-ONNX wrapper around ECAPA-TDNN / CAM++.
 */
interface SpeakerEmbeddingExtractor {
    val embeddingDimension: Int
    val modelName: String
    fun extract(pcm16: ShortArray, sampleRate: Int = 16000): FloatArray
}

/**
 * Upgraded pure-Kotlin speaker verification extractor:
 * - DC offset removal & RMS loudness normalization (resilient to volume / mic distance)
 * - 512-point Radix-2 Cooley-Tukey FFT (full spectrum, no decimation aliasing)
 * - Dynamic voiced-frame gating (ignores silence & steady room noise)
 * - 26 Mel filterbanks -> 20 liftered MFCCs (mean + std = 40)
 * - Delta-MFCC dynamics (std of first 12 deltas = 12)
 * - Autocorrelation pitch/F0 estimate (mean + std = 2)
 * - Spectral centroid & 85% rolloff (mean + std = 4)
 * - Zero-crossing rate (mean + std = 2)
 * Total: 60-dim L2-normalized voice embedding.
 */
class SpectralSpeakerExtractor(
    private val numBands: Int = 26,
    private val numCepstra: Int = 20,
    private val numDelta: Int = 12
) : SpeakerEmbeddingExtractor {
    override val embeddingDimension: Int = numCepstra * 2 + numDelta + 8 // 60 dims
    override val modelName: String = "layla-fft-mfcc-f0-v3"

    override fun extract(pcm16: ShortArray, sampleRate: Int): FloatArray {
        if (pcm16.size < 1024) return FloatArray(embeddingDimension)

        // 1. Remove DC offset, apply 80Hz high-pass rumble filter, and RMS-normalize loudness
        val normalized = preprocess(pcm16, sampleRate)

        val frameSize = 512
        val hopSize = 256
        val window = DoubleArray(frameSize) { i ->
            0.54 - 0.46 * cos(2.0 * PI * i / (frameSize - 1))
        }
        val filterbank = buildMelFilterbank(frameSize, sampleRate, numBands)

        // 2. First pass: compute frame energies to set a dynamic voiced-frame gate
        val energies = mutableListOf<Double>()
        var off = 0
        while (off + frameSize <= normalized.size) {
            var e = 0.0
            for (i in 0 until frameSize) {
                val s = normalized[off + i]
                e += s * s
            }
            energies.add(e / frameSize)
            off += hopSize
        }
        if (energies.isEmpty()) return FloatArray(embeddingDimension)
        val sortedE = energies.sorted()
        val p40 = sortedE[(sortedE.size * 0.40).toInt().coerceIn(0, sortedE.lastIndex)]
        val p90 = sortedE[(sortedE.size * 0.90).toInt().coerceIn(0, sortedE.lastIndex)]
        val energyGate = maxOf(1e-4, maxOf(p40 * 0.85, p90 * 0.08))

        // 3. Extract acoustic features across voiced frames
        val mfccFrames = mutableListOf<FloatArray>()
        val f0Values = mutableListOf<Double>()
        val centroidValues = mutableListOf<Double>()
        val rolloffValues = mutableListOf<Double>()
        val zcrValues = mutableListOf<Double>()

        val real = DoubleArray(frameSize)
        val imag = DoubleArray(frameSize)
        val power = DoubleArray(frameSize / 2)
        val rawFrame = DoubleArray(frameSize)

        var frameIdx = 0
        off = 0
        while (off + frameSize <= normalized.size) {
            if (energies[frameIdx] >= energyGate) {
                var zcr = 0
                for (i in 0 until frameSize) {
                    val cur = normalized[off + i]
                    rawFrame[i] = cur
                    val prev = if (i > 0) normalized[off + i - 1] else cur
                    real[i] = (cur - 0.97 * prev) * window[i]
                    imag[i] = 0.0
                    if (i > 0 && ((cur >= 0.0) != (prev >= 0.0))) zcr++
                }

                fftRadix2(real, imag)

                var totalPower = 0.0
                var weightedFreq = 0.0
                val half = frameSize / 2
                for (k in 1 until half) {
                    val p = real[k] * real[k] + imag[k] * imag[k]
                    power[k] = p
                    totalPower += p
                    weightedFreq += p * (k.toDouble() * sampleRate / frameSize)
                }

                if (totalPower > 1e-9) {
                    // Spectral centroid & 85% rolloff (normalized 0..1)
                    val nyquist = sampleRate / 2.0
                    centroidValues.add((weightedFreq / totalPower) / nyquist)
                    var cum = 0.0
                    var rollBin = half - 1
                    val target = totalPower * 0.85
                    for (k in 1 until half) {
                        cum += power[k]
                        if (cum >= target) {
                            rollBin = k
                            break
                        }
                    }
                    rolloffValues.add(rollBin.toDouble() / half)
                    zcrValues.add(zcr.toDouble() / frameSize)

                    // Mel log energies + liftered MFCCs
                    val logMel = DoubleArray(numBands)
                    for (b in 0 until numBands) {
                        val weights = filterbank[b]
                        var acc = 0.0
                        for (k in 1 until half) {
                            val w = weights[k]
                            if (w > 0.0) acc += power[k] * w
                        }
                        logMel[b] = ln(acc + 1e-10)
                    }
                    mfccFrames.add(dctLiftered(logMel, numCepstra))

                    // Pitch F0 estimate via autocorrelation (70 Hz - 420 Hz human voice range)
                    val f0 = estimatePitchHz(rawFrame, sampleRate)
                    if (f0 > 0.0) f0Values.add(f0 / 420.0)
                }
            }
            frameIdx++
            off += hopSize
        }

        if (mfccFrames.isEmpty()) return FloatArray(embeddingDimension)

        val out = FloatArray(embeddingDimension)
        val n = mfccFrames.size.toDouble()

        // MFCC means (0..numCepstra-1) & stds (numCepstra..2*numCepstra-1)
        // Skip c0 energy dominance by scaling down c0 slightly
        for (c in 0 until numCepstra) {
            var sum = 0.0
            for (v in mfccFrames) sum += v[c]
            val mean = sum / n
            val weight = if (c == 0) 0.20 else 1.0
            out[c] = (mean * weight).toFloat()

            var sq = 0.0
            for (v in mfccFrames) {
                val d = v[c] - mean
                sq += d * d
            }
            out[numCepstra + c] = (sqrt(sq / n) * weight).toFloat()
        }

        // Delta MFCC stds (captures individual articulation rhythm)
        val deltaOffset = numCepstra * 2
        if (mfccFrames.size >= 3) {
            val deltaCount = mfccFrames.size - 2
            for (c in 0 until numDelta) {
                var sum = 0.0
                var sq = 0.0
                for (t in 1 until mfccFrames.size - 1) {
                    val delta = 0.5 * (mfccFrames[t + 1][c] - mfccFrames[t - 1][c])
                    sum += delta
                    sq += delta * delta
                }
                val mean = sum / deltaCount
                val variance = (sq / deltaCount - mean * mean).coerceAtLeast(0.0)
                out[deltaOffset + c] = (sqrt(variance) * 1.4).toFloat()
            }
        }

        // Pitch F0, Spectral Centroid, Rolloff, ZCR (8 dims)
        val statsOffset = deltaOffset + numDelta
        val (f0Mean, f0Std) = meanAndStd(f0Values)
        val (cMean, cStd) = meanAndStd(centroidValues)
        val (rMean, rStd) = meanAndStd(rolloffValues)
        val (zMean, zStd) = meanAndStd(zcrValues)

        // Stronger weights for pitch (scaled gently if few voiced frames) & spectral brightness
        val f0Ratio = (f0Values.size.toDouble() / mfccFrames.size).coerceIn(0.0, 1.0)
        val f0Weight = if (f0Ratio >= 0.25) 1.8 else 0.9 * (f0Ratio / 0.25).coerceAtLeast(0.2)
        out[statsOffset + 0] = (f0Mean * f0Weight).toFloat()
        out[statsOffset + 1] = (f0Std * f0Weight * 0.7).toFloat()
        out[statsOffset + 2] = (cMean * 2.2).toFloat()
        out[statsOffset + 3] = (cStd * 1.6).toFloat()
        out[statsOffset + 4] = (rMean * 1.8).toFloat()
        out[statsOffset + 5] = (rStd * 1.3).toFloat()
        out[statsOffset + 6] = (zMean * 2.0).toFloat()
        out[statsOffset + 7] = (zStd * 1.4).toFloat()

        return SpeakerVerifier.l2Normalize(out)
    }

    private fun preprocess(pcm16: ShortArray, sampleRate: Int): DoubleArray {
        var mean = 0.0
        for (s in pcm16) mean += s.toDouble()
        mean /= pcm16.size

        // Single-pole 80Hz high-pass filter removes wind/handling rumble & AC hum
        val rc = 1.0 / (2.0 * PI * 80.0)
        val dt = 1.0 / sampleRate.coerceAtLeast(8000)
        val alpha = rc / (rc + dt)

        val out = DoubleArray(pcm16.size)
        var prevIn = 0.0
        var prevOut = 0.0
        var sumSq = 0.0
        for (i in pcm16.indices) {
            val x = (pcm16[i].toDouble() - mean) / 32768.0
            val y = alpha * (prevOut + x - prevIn)
            prevIn = x
            prevOut = y
            out[i] = y
            sumSq += y * y
        }
        val rms = sqrt(sumSq / out.size)
        if (rms > 1e-6) {
            val targetRms = 0.08
            val gain = (targetRms / rms).coerceIn(0.25, 12.0)
            for (i in out.indices) out[i] = (out[i] * gain).coerceIn(-1.0, 1.0)
        }
        return out
    }

    private fun fftRadix2(real: DoubleArray, imag: DoubleArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wLenR = cos(ang)
            val wLenI = sin(ang)
            var i = 0
            while (i < n) {
                var wR = 1.0
                var wI = 0.0
                for (k in 0 until len / 2) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + len / 2] * wR - imag[i + k + len / 2] * wI
                    val vI = real[i + k + len / 2] * wI + imag[i + k + len / 2] * wR
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + len / 2] = uR - vR
                    imag[i + k + len / 2] = uI - vI
                    val nextR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextR
                }
                i += len
            }
            len = len shl 1
        }
    }

    private fun buildMelFilterbank(frameSize: Int, sampleRate: Int, bands: Int): Array<DoubleArray> {
        val half = frameSize / 2
        val minMel = hzToMel(60.0)
        val maxMel = hzToMel((sampleRate / 2.0).coerceAtMost(7600.0))
        val freqs = DoubleArray(bands + 2) { i ->
            melToHz(minMel + (maxMel - minMel) * i / (bands + 1))
        }
        return Array(bands) { b ->
            val fLow = freqs[b]
            val fMid = freqs[b + 1]
            val fHigh = freqs[b + 2]
            DoubleArray(half) { k ->
                val f = k.toDouble() * sampleRate / frameSize
                when {
                    f in fLow..fMid -> (f - fLow) / (fMid - fLow + 1e-6)
                    f in fMid..fHigh -> (fHigh - f) / (fHigh - fMid + 1e-6)
                    else -> 0.0
                }
            }
        }
    }

    private fun dctLiftered(input: DoubleArray, count: Int): FloatArray {
        val n = input.size
        val out = FloatArray(count)
        for (k in 0 until count) {
            var sum = 0.0
            for (i in 0 until n) {
                sum += input[i] * cos(PI * k * (2 * i + 1) / (2.0 * n))
            }
            // Sinusoidal liftering boosts mid-order formant cepstra for speaker identity
            val lifter = if (k == 0) 1.0 else 1.0 + 11.0 * sin(PI * k / 22.0)
            out[k] = (sum * lifter * 0.1).toFloat()
        }
        return out
    }

    private fun estimatePitchHz(frame: DoubleArray, sampleRate: Int): Double {
        val minLag = sampleRate / 420
        val maxLag = (sampleRate / 70).coerceAtMost(frame.size / 2)
        var energy0 = 0.0
        for (v in frame) energy0 += v * v
        if (energy0 < 1e-6) return 0.0

        var bestCorr = 0.0
        var bestLag = 0
        for (lag in minLag..maxLag) {
            var corr = 0.0
            var i = 0
            while (i < frame.size - lag) {
                corr += frame[i] * frame[i + lag]
                i++
            }
            if (corr > bestCorr) {
                bestCorr = corr
                bestLag = lag
            }
        }
        val normalizedPeak = bestCorr / energy0
        return if (bestLag > 0 && normalizedPeak >= 0.32) {
            sampleRate.toDouble() / bestLag
        } else {
            0.0
        }
    }

    private fun meanAndStd(values: List<Double>): Pair<Double, Double> {
        if (values.isEmpty()) return 0.0 to 0.0
        val mean = values.average()
        var sq = 0.0
        for (v in values) {
            val d = v - mean
            sq += d * d
        }
        return mean to sqrt(sq / values.size)
    }

    private fun hzToMel(hz: Double): Double = 2595.0 * ln(1.0 + hz / 700.0) / ln(10.0)
    private fun melToHz(mel: Double): Double = 700.0 * (10.0.pow(mel / 2595.0) - 1.0)
}

data class VoiceprintProfile(
    val centroid: FloatArray,
    val templates: List<FloatArray>,
    val modelName: String,
    val calibratedThreshold: Float = 0.72f
)

data class VerificationResult(
    val verified: Boolean,
    val score: Float,
    val centroidScore: Float,
    val bestTemplateScore: Float,
    val threshold: Float,
    val modelName: String
)

class SpeakerVerifier(
    private val extractor: SpeakerEmbeddingExtractor = SpectralSpeakerExtractor(),
    private val defaultThreshold: Float = 0.72f
) {
    val modelName: String get() = extractor.modelName

    fun extractEmbedding(pcm16: ShortArray, sampleRate: Int = 16000): FloatArray =
        extractor.extract(pcm16, sampleRate)

    fun createProfile(samples: List<ShortArray>, sampleRate: Int = 16000): VoiceprintProfile {
        require(samples.isNotEmpty()) { "At least one voice sample is required." }
        val templates = samples.map { extractor.extract(it, sampleRate) }
        val centroid = computeCentroid(templates)
        val calibrated = calibrateThreshold(templates)
        return VoiceprintProfile(
            centroid = centroid,
            templates = templates,
            modelName = extractor.modelName,
            calibratedThreshold = calibrated
        )
    }

    /**
     * Auto-calibrates a personal similarity threshold from the owner's own enrollment samples
     * so mic differences and natural tone shifts don't falsely lock out the real owner.
     */
    fun calibrateThreshold(templates: List<FloatArray>): Float {
        if (templates.size < 2) return defaultThreshold
        var sum = 0.0
        var pairs = 0
        for (i in templates.indices) {
            for (j in i + 1 until templates.size) {
                sum += cosineSimilarity(templates[i], templates[j])
                pairs++
            }
        }
        val meanIntraSim = if (pairs > 0) (sum / pairs).toFloat() else defaultThreshold + 0.12f
        return (meanIntraSim - 0.14f).coerceIn(0.64f, 0.85f)
    }

    fun createEnrollmentCentroid(samples: List<ShortArray>, sampleRate: Int = 16000): FloatArray =
        createProfile(samples, sampleRate).centroid

    fun checkSampleConsistency(newPcm: ShortArray, existingSamples: List<ShortArray>): Float {
        if (existingSamples.isEmpty()) return 1f
        val newEmb = extractor.extract(newPcm)
        val existingEmbs = existingSamples.map { extractor.extract(it) }
        return existingEmbs.maxOf { cosineSimilarity(newEmb, it) }
    }

    fun verify(
        candidatePcm: ShortArray,
        profile: VoiceprintProfile,
        threshold: Float = profile.calibratedThreshold,
        sampleRate: Int = 16000
    ): VerificationResult {
        val candidate = extractor.extract(candidatePcm, sampleRate)
        val centroidScore = cosineSimilarity(candidate, profile.centroid)
        val bestTemplateScore = if (profile.templates.isNotEmpty()) {
            profile.templates.maxOf { cosineSimilarity(candidate, it) }
        } else {
            centroidScore
        }
        // Fused score balances general voice centroid + closest real utterance template
        val fused = (0.55f * centroidScore + 0.45f * bestTemplateScore).coerceIn(-1f, 1f)
        return VerificationResult(
            verified = fused >= threshold,
            score = fused,
            centroidScore = centroidScore,
            bestTemplateScore = bestTemplateScore,
            threshold = threshold,
            modelName = extractor.modelName
        )
    }

    fun verify(
        candidatePcm: ShortArray,
        enrolledCentroid: FloatArray,
        threshold: Float = defaultThreshold,
        sampleRate: Int = 16000
    ): VerificationResult = verify(
        candidatePcm = candidatePcm,
        profile = VoiceprintProfile(enrolledCentroid, listOf(enrolledCentroid), extractor.modelName),
        threshold = threshold,
        sampleRate = sampleRate
    )

    companion object {
        fun computeCentroid(embeddings: List<FloatArray>): FloatArray {
            val dim = embeddings.first().size
            val centroid = FloatArray(dim)
            for (emb in embeddings) {
                for (i in 0 until dim) centroid[i] += emb[i]
            }
            for (i in 0 until dim) centroid[i] /= embeddings.size.toFloat()
            return l2Normalize(centroid)
        }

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
