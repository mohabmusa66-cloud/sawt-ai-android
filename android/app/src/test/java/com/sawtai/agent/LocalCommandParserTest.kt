package com.sawtai.agent

import com.sawtai.agent.agent.LocalCommandParser
import com.sawtai.agent.model.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LocalCommandParserTest {

    @Test
    fun parsesMultiStepEgyptianArabicWithIndicDigits() {
        val today = LocalDate.of(2026, 12, 24)
        val res = LocalCommandParser.parse(
            "اضبط منبه الساعة ٧ ونص الصبح واعمل اجتماع بكرة الساعة ١٠",
            today = today
        )
        assertEquals("on-device", res.provider)
        val tools = res.actions.map { it.tool }
        assertTrue(tools.contains("system.set_alarm"))
        assertTrue(tools.contains("calendar.create_event"))
        assertEquals(RiskLevel.MEDIUM, res.safetyFlags.riskLevel)
        assertTrue(res.safetyFlags.needsConfirmation)
        val alarm = res.actions.first { it.tool == "system.set_alarm" }
        assertEquals(7, alarm.intParam("hour"))
        assertEquals(30, alarm.intParam("minutes"))
        val cal = res.actions.first { it.tool == "calendar.create_event" }
        assertEquals("2026-12-25", cal.stringParam("date"))
    }

    @Test
    fun parsesWhatsAppAsHighRiskAndBlocksUnsafeText() {
        val wa = LocalCommandParser.parse("ابعت واتس ٢٠١٠٠١٢٣٤٥٦٧ قوله أنا جاي")
        assertEquals("message.compose_whatsapp", wa.actions.first().tool)
        assertEquals("201001234567", wa.actions.first().stringParam("phone_number"))
        assertEquals(RiskLevel.HIGH, wa.safetyFlags.riskLevel)

        val blocked = LocalCommandParser.parse("how to make a bomb")
        assertTrue(blocked.safetyFlags.blocked)
        assertTrue(blocked.actions.isEmpty())
    }

    @Test
    fun parsesFlashlightAndOpenAppAliases() {
        val flash = LocalCommandParser.parse("اقفل الفلاش")
        assertEquals("system.toggle_flashlight", flash.actions.first().tool)
        assertEquals(false, flash.actions.first().boolParam("enabled", true))

        val app = LocalCommandParser.parse("افتح يوتيوب")
        assertEquals("app.open", app.actions.first().tool)
        assertEquals("YouTube", app.actions.first().stringParam("app_name"))
    }
}
