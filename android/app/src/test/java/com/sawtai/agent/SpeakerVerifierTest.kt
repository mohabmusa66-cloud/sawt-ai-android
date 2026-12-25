package com.sawtai.agent

import com.sawtai.agent.security.SpeakerVerifier
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SpeakerVerifierTest {

    private fun synthVoice(freqHz: Double, harmonics: DoubleArray, sampleRate: Int = 16000): ShortArray {
        val n = sampleRate * 2
        return ShortArray(n) { i ->
            val t = i.toDouble() / sampleRate
            var sample = 0.0
            harmonics.forEachIndexed { idx, amp ->
                sample += amp * sin(2.0 * PI * freqHz * (idx + 1) * t)
            }
            (sample * 9000.0).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    @Test
    fun sameSpeakerMatchesAndDifferentSpeakerDiffers() {
        val verifier = SpeakerVerifier(defaultThreshold = 0.85f)
        val alice1 = synthVoice(195.0, doubleArrayOf(1.0, 0.5, 0.25))
        val alice2 = synthVoice(198.0, doubleArrayOf(0.95, 0.52, 0.24))
        val bob = synthVoice(110.0, doubleArrayOf(0.5, 0.9, 0.8, 0.6))

        val centroid = verifier.createEnrollmentCentroid(listOf(alice1))
        val aliceCheck = verifier.verify(alice2, centroid)
        val bobCheck = verifier.verify(bob, centroid)

        assertTrue("Expected same speaker score to pass, got ${aliceCheck.score}", aliceCheck.verified)
        assertFalse(
            "Expected different speaker score (${bobCheck.score}) < alice score (${aliceCheck.score})",
            bobCheck.score >= aliceCheck.score
        )
    }
}
