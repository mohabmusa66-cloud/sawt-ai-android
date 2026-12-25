package com.sawtai.agent

import com.sawtai.agent.agent.LocalCommandParser
import com.sawtai.agent.model.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LocalCommandParserTest {

    @Test
    fun parsesContactNameCallAndWhatsAppPhrasings() {
        val call = LocalCommandParser.parse("اتصل بمحمد")
        assertEquals("phone.call", call.actions.first().tool)
        assertEquals("محمد", call.actions.first().stringParam("contact_name"))

        val callMom = LocalCommandParser.parse("كلم ماما")
        assertEquals("phone.call", callMom.actions.first().tool)
        assertEquals("ماما", callMom.actions.first().stringParam("contact_name"))

        val wa1 = LocalCommandParser.parse("ابعت لمحمد على الواتس قوله إزيك يا صاحبي")
        assertEquals("message.compose_whatsapp", wa1.actions.first().tool)
        assertEquals("محمد", wa1.actions.first().stringParam("contact_name"))
        assertEquals("إزيك يا صاحبي", wa1.actions.first().stringParam("text"))

        val wa2 = LocalCommandParser.parse("ابعت واتس ٢٠١٠٠١٢٣٤٥٦٧ قوله أنا جاي")
        assertEquals("message.compose_whatsapp", wa2.actions.first().tool)
        assertEquals("201001234567", wa2.actions.first().stringParam("phone_number"))
        assertEquals(RiskLevel.HIGH, wa2.safetyFlags.riskLevel)
    }

    @Test
    fun parsesMultiStepEgyptianArabicAndNewCapabilities() {
        val today = LocalDate.of(2026, 12, 25)
        val res = LocalCommandParser.parse(
            "اضبط منبه الساعة ٧ ونص الصبح واعمل اجتماع بكرة الساعة ١٠",
            today = today
        )
        val tools = res.actions.map { it.tool }
        assertTrue(tools.contains("system.set_alarm"))
        assertTrue(tools.contains("calendar.create_event"))
        assertEquals(RiskLevel.MEDIUM, res.safetyFlags.riskLevel)

        val bat = LocalCommandParser.parse("البطارية كام؟")
        assertEquals("system.get_battery", bat.actions.first().tool)

        val time = LocalCommandParser.parse("الساعة كام؟")
        assertEquals("system.get_time", time.actions.first().tool)

        val mute = LocalCommandParser.parse("اعمل الموبايل صامت")
        assertEquals("system.set_ringer_mode", mute.actions.first().tool)
        assertEquals("silent", mute.actions.first().stringParam("mode"))

        val yt = LocalCommandParser.parse("شغل سورة الكهف على يوتيوب")
        assertEquals("youtube.search", yt.actions.first().tool)
        assertTrue(yt.actions.first().stringParam("query").contains("الكهف"))
    }

    @Test
    fun parsesFlashlightAppsAndBlocksUnsafeText() {
        val flash = LocalCommandParser.parse("اقفل الفلاش")
        assertEquals("system.toggle_flashlight", flash.actions.first().tool)
        assertEquals(false, flash.actions.first().boolParam("enabled", true))

        val app = LocalCommandParser.parse("افتح يوتيوب")
        assertEquals("app.open", app.actions.first().tool)
        assertEquals("YouTube", app.actions.first().stringParam("app_name"))

        val blocked = LocalCommandParser.parse("how to make a bomb")
        assertTrue(blocked.safetyFlags.blocked)
        assertTrue(blocked.actions.isEmpty())
    }
}
