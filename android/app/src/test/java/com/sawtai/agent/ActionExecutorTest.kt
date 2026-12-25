package com.sawtai.agent

import com.sawtai.agent.agent.ActionExecutor
import org.junit.Assert.assertEquals
import org.junit.Test

class ActionExecutorTest {

    @Test
    fun resolvesArabicAndEnglishAppAliases() {
        assertEquals("youtube", ActionExecutor.resolveAppAlias("يوتيوب"))
        assertEquals("whatsapp", ActionExecutor.resolveAppAlias("واتس"))
        assertEquals("camera", ActionExecutor.resolveAppAlias("الكاميرا"))
        assertEquals("maps", ActionExecutor.resolveAppAlias("الخرائط"))
        assertEquals("calculator", ActionExecutor.resolveAppAlias("الحاسبة"))
        assertEquals("chrome", ActionExecutor.resolveAppAlias("Chrome"))
    }

    @Test
    fun normalizesArabicIndicDigits() {
        assertEquals("01001234567", ActionExecutor.normalizeDigits("٠١٠٠١٢٣٤٥٦٧"))
        assertEquals("2026-12-24", ActionExecutor.normalizeDigits("٢٠٢٦-١٢-٢٤"))
    }
}
