package com.sawtai.agent

import com.sawtai.agent.agent.LocalCommandParser
import com.sawtai.agent.voice.EgyptianSpeechFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EgyptianSpeechFormatterTest {

    @Test
    fun convertsFushaSlipsSymbolsAndAbbreviationsToEgyptianSpeech() {
        val shaped = EgyptianSpeechFormatter.formatForSpeech("حسناً! **البطارية** 80% ✓ على WhatsApp")
        assertTrue(shaped.contains("تمام"))
        assertTrue(shaped.contains("في المية"))
        assertTrue(shaped.contains("واتس"))
        assertFalse(shaped.contains("**"))
        assertFalse(shaped.contains("✓"))
    }

    @Test
    fun verbatimModePreservesExactSentenceWhileStrippingMarkdown() {
        val verbatim = EgyptianSpeechFormatter.formatForSpeech("ماذا تريد الآن؟", colloquialize = false)
        assertEquals("ماذا تريد الآن؟", verbatim)
    }

    @Test
    fun parsesChainedMultiStepEgyptianCommands() {
        val res = LocalCommandParser.parseChained("ولّع الفلاش وبعدين اعمل الموبايل صامت وكمان البطارية كام")
        val tools = res.actions.map { it.tool }
        assertTrue(tools.contains("system.toggle_flashlight"))
        assertTrue(tools.contains("system.set_ringer_mode"))
        assertTrue(tools.contains("system.get_battery"))
        assertEquals(3, tools.size)
    }

    @Test
    fun doesNotSplitWhatsAppOrVerbatimReadCommands() {
        val wa = LocalCommandParser.parseChained("ابعت لمحمد على الواتس قوله روح وبعدين كلمني")
        assertEquals(1, wa.actions.size)
        assertEquals("message.compose_whatsapp", wa.actions.first().tool)

        val read = LocalCommandParser.parseChained("اقري: أنا بحب مصر وبعدين بحب القهوة")
        assertEquals(1, read.actions.size)
        assertEquals("tts.speak_text", read.actions.first().tool)
        assertTrue(read.actions.first().stringParam("text").contains("وبعدين"))
    }
}
