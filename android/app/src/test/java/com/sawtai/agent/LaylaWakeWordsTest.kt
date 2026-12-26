package com.sawtai.agent

import com.sawtai.agent.agent.LocalCommandParser
import com.sawtai.agent.voice.LaylaWakeWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LaylaWakeWordsTest {

    @Test
    fun matchesArabicAndEnglishWakeWordVariants() {
        val m1 = LaylaWakeWords.match("يا ليلي")
        assertTrue(m1.matched)
        assertEquals("", m1.commandAfterWake)

        val m2 = LaylaWakeWords.match("يا ليلى اتصل بماما")
        assertTrue(m2.matched)
        assertEquals("اتصل بماما", m2.commandAfterWake)

        val m3 = LaylaWakeWords.match("ليلي ولّع الفلاش")
        assertTrue(m3.matched)
        assertEquals("ولّع الفلاش", m3.commandAfterWake)

        val m4 = LaylaWakeWords.match("Hey Layla turn on flashlight")
        assertTrue(m4.matched)
        assertEquals("turn on flashlight", m4.commandAfterWake)

        val m5 = LaylaWakeWords.match("افتح يوتيوب")
        assertFalse(m5.matched)
    }

    @Test
    fun parserStripsWakeWordAndRepliesInEgyptianArabic() {
        val cmd = LocalCommandParser.parse("يا ليلي ولّع الفلاش")
        assertEquals("system.toggle_flashlight", cmd.actions.first().tool)

        val greet = LocalCommandParser.parse("إزيك يا ليلي")
        assertTrue(greet.replyAr.contains("زي الفل"))

        val name = LocalCommandParser.parse("اسمك إيه")
        assertTrue(name.replyAr.contains("ليلي"))

        val read = LocalCommandParser.parse("اقري: أهلاً بيكم في برنامج ليلي")
        assertEquals("tts.speak_text", read.actions.first().tool)
        assertEquals("أهلاً بيكم في برنامج ليلي", read.actions.first().stringParam("text"))

        val joke = LocalCommandParser.parse("قولي نكتة")
        assertTrue(joke.actions.isEmpty())
        assertFalse(LocalCommandParser.isUnmatchedFallback(joke))

        val generalQ = LocalCommandParser.parse("إيه هي عاصمة البرازيل")
        assertTrue(LocalCommandParser.isUnmatchedFallback(generalQ))
    }
}
