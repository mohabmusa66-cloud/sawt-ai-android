package com.sawtai.agent

import com.sawtai.agent.security.SpeakerVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SpeakerVerifierTest {

    private fun synthVoice(
        freqHz: Double,
        harmonics: DoubleArray,
        gain: Double = 9000.0,
        sampleRate: Int = 16000
    ): ShortArray {
        val n = sampleRate * 2
        return ShortArray(n) { i ->
            val t = i.toDouble() / sampleRate
            var sample = 0.0
            harmonics.forEachIndexed { idx, amp ->
                sample += amp * sin(2.0 * PI * freqHz * (idx + 1) * t)
            }
            (sample * gain).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    @Test
    fun sameSpeakerMatchesEvenAtDifferentVolumeAndDifferentSpeakerScoresLower() {
        val verifier = SpeakerVerifier(defaultThreshold = 0.85f)
        val aliceNormal = synthVoice(205.0, doubleArrayOf(1.0, 0.55, 0.25, 0.1), gain = 9000.0)
        val aliceQuiet = synthVoice(208.0, doubleArrayOf(0.95, 0.52, 0.24, 0.11), gain = 2500.0)
        val bob = synthVoice(105.0, doubleArrayOf(0.45, 0.95, 0.85, 0.65), gain = 9000.0)

        val profile = verifier.createProfile(listOf(aliceNormal))
        assertEquals(60, profile.centroid.size)

        val aliceCheck = verifier.verify(aliceQuiet, profile)
        val bobCheck = verifier.verify(bob, profile)

        assertTrue("Expected quiet same-speaker sample to pass, got ${aliceCheck.score}", aliceCheck.verified)
        assertFalse(
            "Expected different speaker (${bobCheck.score}) < same speaker (${aliceCheck.score})",
            bobCheck.score >= aliceCheck.score
        )
    }
}
