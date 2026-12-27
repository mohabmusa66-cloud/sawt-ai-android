package com.sawtai.agent

import com.sawtai.agent.agent.LearningCommand
import com.sawtai.agent.agent.LocalCommandParser
import com.sawtai.agent.data.LaylaMemoryStore
import com.sawtai.agent.security.SpeakerVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class LaylaMemoryTest {

    @Test
    fun parsesUserNameAndFactsInEgyptian() {
        val nameCmd = LocalCommandParser.parseLearningCommand("يا ليلي اسمي مهاب")
        assertTrue(nameCmd is LearningCommand.SetUserName)
        assertEquals("مهاب", (nameCmd as LearningCommand.SetUserName).name)

        val factCmd = LocalCommandParser.parseLearningCommand("افتكري إني بحب القهوة السادة")
        assertTrue(factCmd is LearningCommand.LearnFact)
        assertEquals("بحب القهوة السادة", (factCmd as LearningCommand.LearnFact).fact)

        val likeCmd = LocalCommandParser.parseLearningCommand("أنا بشتغل مبرمج")
        assertTrue(likeCmd is LearningCommand.LearnFact)
        assertEquals("بشتغل مبرمج", (likeCmd as LearningCommand.LearnFact).fact)
    }

    @Test
    fun parsesRecallForgetAndTeachSkillCommands() {
        assertTrue(LocalCommandParser.parseLearningCommand("فاكراني؟") is LearningCommand.RecallMemory)
        assertTrue(LocalCommandParser.parseLearningCommand("انسي اللي تعرفيه عني") is LearningCommand.ForgetMemory)
        assertTrue(LocalCommandParser.parseLearningCommand("إيه المهارات اللي اتعلمتيها؟") is LearningCommand.ListSkills)

        val teach = LocalCommandParser.parseLearningCommand("اتعلمي لما أقول رايح الجيم شغل يوتيوب")
        assertNotNull(teach)
        assertTrue(teach is LearningCommand.TeachSkill)
        val ts = teach as LearningCommand.TeachSkill
        assertEquals("رايح الجيم", ts.trigger)
        assertEquals("شغل يوتيوب", ts.command)
    }

    @Test
    fun buildsFriendContextProperly() {
        val ctx = LaylaMemoryStore.buildFriendContext("مهاب", listOf("بيحب القهوة", "بيشتغل مبرمج"))
        assertTrue(ctx.contains("مهاب"))
        assertTrue(ctx.contains("بيحب القهوة"))
        assertTrue(ctx.contains("بيشتغل مبرمج"))
    }

    @Test
    fun calibratesThresholdAndVerifiesSameSyntheticVoice() {
        val verifier = SpeakerVerifier()
        fun synthVoice(freqHz: Double, amp: Double): ShortArray =
            ShortArray(16000) { i ->
                val t = i / 16000.0
                val wave = 0.6 * sin(2.0 * PI * freqHz * t) + 0.3 * sin(2.0 * PI * (freqHz * 2.0) * t) + 0.1 * sin(2.0 * PI * (freqHz * 3.0) * t)
                (wave * amp * 20000.0).toInt().coerceIn(-32767, 32767).toShort()
            }

        val enroll = listOf(synthVoice(150.0, 0.9), synthVoice(152.0, 0.7), synthVoice(149.0, 0.8))
        val profile = verifier.createProfile(enroll)
        assertTrue(profile.calibratedThreshold in 0.64f..0.85f)

        val res = verifier.verify(synthVoice(151.0, 0.6), profile)
        assertTrue("Expected real owner synthetic voice to pass calibration (score=${res.score}, thr=${res.threshold})", res.verified)
    }

    @Test
    fun parsesOnlineStructuredActionsAndFiltersDisallowedTools() {
        val client = com.sawtai.agent.agent.FreeAiClient()
        val raw = """
            ```json
            {"reply": "حاضر، فتحتلك يوتيوب.", "actions": [
              {"tool": "youtube.search", "params": {"query": "عمرو دياب"}, "summary_ar": "تشغيل عمرو دياب"},
              {"tool": "evil.hack", "params": {}, "summary_ar": "bad"}
            ]}
            ```
        """.trimIndent()
        val resp = client.parseStructuredResponse("شغلي عمرو دياب", raw)
        assertEquals("حاضر، فتحتلك يوتيوب.", resp.replyAr)
        assertEquals(1, resp.actions.size)
        assertEquals("youtube.search", resp.actions.first().tool)
    }

    @Test
    fun parsesMediaControlsAndNewEgyptianApps() {
        val pause = LocalCommandParser.parseChained("وقّف الأغنية")
        assertEquals("media.control", pause.actions.first().tool)

        val next = LocalCommandParser.parseChained("الأغنية اللي بعدها")
        assertEquals("media.control", next.actions.first().tool)

        val anghami = LocalCommandParser.parseChained("افتح أنغامي")
        assertEquals("app.open", anghami.actions.first().tool)
        assertEquals("Anghami", anghami.actions.first().stringParam("app_name"))
    }

    @Test
    fun detectsSmartAiProviderFromApiKeyPrefix() {
        val client = com.sawtai.agent.agent.FreeAiClient()
        assertEquals(com.sawtai.agent.agent.SmartProviderKind.GROQ, client.detectProvider("gsk_test123"))
        assertEquals(com.sawtai.agent.agent.SmartProviderKind.GEMINI, client.detectProvider("AIzaSyDummy"))
        assertEquals(com.sawtai.agent.agent.SmartProviderKind.OPENROUTER, client.detectProvider("sk-or-v1-abc"))
        assertEquals(com.sawtai.agent.agent.SmartProviderKind.OPENAI, client.detectProvider("sk-proj-abc"))
        assertEquals(com.sawtai.agent.agent.SmartProviderKind.POLLINATIONS, client.detectProvider(""))
    }

    @Test
    fun parsesVoiceTutGradioSseAudioUrlCleanly() {
        val sseWithUrl = """
            event: complete
            data: [{"url": "https://a7mid-voicetut-tts.hf.space/gradio_api/file=/tmp/gradio/hanan.wav", "orig_name": "hanan.wav"}]
        """.trimIndent()
        assertEquals(
            "https://a7mid-voicetut-tts.hf.space/gradio_api/file=/tmp/gradio/hanan.wav",
            com.sawtai.agent.voice.VoiceTutClient.parseAudioUrlFromSse(sseWithUrl, "https://a7mid-voicetut-tts.hf.space")
        )

        val sseWithErrorAndPath = """
            event: error
            data: [{"url": "https://bad.example/err.wav"}]
            event: complete
            data: [{"path": "/tmp/gradio/out.wav"}]
        """.trimIndent()
        assertEquals(
            "https://danibrahim-voicetut-tts.hf.space/gradio_api/file=/tmp/gradio/out.wav",
            com.sawtai.agent.voice.VoiceTutClient.parseAudioUrlFromSse(sseWithErrorAndPath, "https://danibrahim-voicetut-tts.hf.space/")
        )
    }
}
