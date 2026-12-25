package com.sawtai.agent.agent

import com.sawtai.agent.model.AgentAction
import com.sawtai.agent.model.CommandResponse
import com.sawtai.agent.model.RiskLevel
import com.sawtai.agent.model.SafetyFlags
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.util.UUID

/**
 * On-device Egyptian-Arabic & English command parser so the installed APK works
 * out of the box for testing without requiring a running backend server.
 */
object LocalCommandParser {
    private val blockedPatterns = listOf(
        Regex("\\b(how to make a bomb|kill yourself|suicide method)\\b", RegexOption.IGNORE_CASE),
        Regex("(طريقة صنع قنبلة|ازاي انتحر|كيف أنتحر)")
    )

    private val appAliases = listOf(
        "يوتيوب" to "YouTube",
        "اليوتيوب" to "YouTube",
        "youtube" to "YouTube",
        "واتساب" to "WhatsApp",
        "الواتساب" to "WhatsApp",
        "واتس" to "WhatsApp",
        "whatsapp" to "WhatsApp",
        "الكاميرا" to "Camera",
        "كاميرا" to "Camera",
        "camera" to "Camera",
        "الخرائط" to "Maps",
        "خرائط" to "Maps",
        "maps" to "Maps",
        "كروم" to "Chrome",
        "chrome" to "Chrome",
        "الآلة الحاسبة" to "Calculator",
        "الحاسبة" to "Calculator",
        "حاسبة" to "Calculator",
        "calculator" to "Calculator"
    )

    fun parse(rawText: String, today: LocalDate = LocalDate.now()): CommandResponse {
        val cleanText = ActionExecutor.normalizeDigits(rawText.trim())
        val reqId = "loc_${UUID.randomUUID().toString().take(10)}"

        if (blockedPatterns.any { it.containsMatchIn(cleanText) }) {
            val reason = "عذراً، لا أستطيع المساعدة في هذا الطلب لاعتبارات السلامة."
            return CommandResponse(
                requestId = reqId,
                provider = "on-device",
                transcript = cleanText,
                replyAr = reason,
                safetyFlags = SafetyFlags(blocked = true, blockReason = reason),
                actions = emptyList()
            )
        }

        val lower = cleanText.lowercase()
        val actions = mutableListOf<AgentAction>()
        val replies = mutableListOf<String>()

        // Flashlight
        if (listOf("فلاش", "كشاف", "flashlight", "torch").any { it in lower }) {
            val turnOff = listOf("اقفل", "اطفي", "طفي", "off", "stop").any { it in lower }
            val enabled = !turnOff
            actions.add(
                AgentAction(
                    tool = "system.toggle_flashlight",
                    params = buildJsonObject { put("enabled", enabled) },
                    risk = RiskLevel.LOW,
                    summaryAr = if (enabled) "تشغيل الفلاش" else "إطفاء الفلاش"
                )
            )
            replies.add(if (enabled) "هشغل الفلاش دلوقتي." else "هطفي الفلاش دلوقتي.")
        }

        // Alarm
        if (listOf("منبه", "اصحى", "صحيني", "alarm").any { it in lower }) {
            val (hour, minutes) = extractTime(lower, defaultHour = 7)
            val hhmm = "%02d:%02d".format(hour, minutes)
            actions.add(
                AgentAction(
                    tool = "system.set_alarm",
                    params = buildJsonObject {
                        put("hour", hour)
                        put("minutes", minutes)
                        put("label", "منبه صوتي")
                    },
                    risk = RiskLevel.LOW,
                    summaryAr = "ضبط منبه الساعة $hhmm"
                )
            )
            replies.add("هضبطلك منبه الساعة $hhmm.")
        }

        // Timer
        if (listOf("مؤقت", "تايمر", "timer").any { it in lower }) {
            val seconds = extractDurationSeconds(lower)
            actions.add(
                AgentAction(
                    tool = "system.set_timer",
                    params = buildJsonObject {
                        put("seconds", seconds)
                        put("label", "مؤقت صوتي")
                    },
                    risk = RiskLevel.LOW,
                    summaryAr = "ضبط مؤقت لمدة $seconds ثانية"
                )
            )
            replies.add("بدأتلك مؤقت لمدة $seconds ثانية.")
        }

        // Volume
        if (listOf("الصوت", "volume").any { it in lower }) {
            val num = Regex("\\d+").find(lower)?.value?.toIntOrNull()
            if (num != null) {
                val level = num.coerceIn(0, 100)
                val stream = when {
                    "منبه" in lower -> "alarm"
                    "رنين" in lower -> "ring"
                    else -> "media"
                }
                actions.add(
                    AgentAction(
                        tool = "system.set_volume",
                        params = buildJsonObject {
                            put("level_percent", level)
                            put("stream", stream)
                        },
                        risk = RiskLevel.LOW,
                        summaryAr = "ضبط الصوت إلى $level%"
                    )
                )
                replies.add("هضبط مستوى الصوت على $level%.")
            }
        }

        // Wi-Fi / Settings panel
        if (listOf("واي فاي", "الواي فاي", "wifi", "إنترنت", "النت").any { it in lower }) {
            actions.add(
                AgentAction(
                    tool = "system.open_settings_panel",
                    params = buildJsonObject { put("panel", "wifi") },
                    risk = RiskLevel.LOW,
                    summaryAr = "فتح لوحة الواي فاي"
                )
            )
            replies.add("هفتحلك لوحة إعدادات الواي فاي.")
        } else if (listOf("بلوتوث", "bluetooth").any { it in lower }) {
            actions.add(
                AgentAction(
                    tool = "system.open_settings_panel",
                    params = buildJsonObject { put("panel", "bluetooth") },
                    risk = RiskLevel.LOW,
                    summaryAr = "فتح إعدادات البلوتوث"
                )
            )
            replies.add("هفتحلك إعدادات البلوتوث.")
        }

        // Calendar event
        if (listOf("تقويم", "اجتماع", "موعد", "calendar", "meeting").any { it in lower }) {
            val (hour, minutes) = extractTime(lower, defaultHour = 10)
            val date = if ("بكرة" in lower || "بكره" in lower || "tomorrow" in lower) {
                today.plusDays(1)
            } else {
                today
            }
            val title = if ("اجتماع" in lower) "اجتماع" else "موعد"
            val dateStr = date.toString()
            val hhmm = "%02d:%02d".format(hour, minutes)
            actions.add(
                AgentAction(
                    tool = "calendar.create_event",
                    params = buildJsonObject {
                        put("title", title)
                        put("date", dateStr)
                        put("hour", hour)
                        put("minutes", minutes)
                        put("duration_minutes", 60)
                    },
                    risk = RiskLevel.MEDIUM,
                    summaryAr = "إنشاء $title يوم $dateStr الساعة $hhmm"
                )
            )
            replies.add("جهزت لك حدث في التقويم وبانتظار تأكيدك.")
        }

        // Dial phone
        if (listOf("اتصل", "كلم", "رِن على", "رن على", "call", "dial").any { it in lower }) {
            val numMatch = Regex("(\\+?\\d[\\d\\s-]{5,18})").find(cleanText)
            if (numMatch != null) {
                val number = numMatch.value.replace(Regex("[\\s-]"), "")
                actions.add(
                    AgentAction(
                        tool = "phone.dial",
                        params = buildJsonObject {
                            put("phone_number", number)
                            put("contact_name", "")
                        },
                        risk = RiskLevel.MEDIUM,
                        summaryAr = "تجهيز اتصال بالرقم $number"
                    )
                )
                replies.add("جهزتلك الاتصال بالرقم $number، أكد علشان أفتح شاشة الاتصال.")
            }
        }

        // WhatsApp draft
        if (listOf("رسالة واتس", "ابعت واتس", "واتساب ل", "send whatsapp").any { it in lower }) {
            val num = Regex("(\\+?\\d{8,15})").find(cleanText)?.value.orEmpty()
            val msg = if ("قوله" in cleanText) cleanText.substringAfter("قوله").trim() else cleanText
            actions.add(
                AgentAction(
                    tool = "message.compose_whatsapp",
                    params = buildJsonObject {
                        put("phone_number", num)
                        put("text", msg)
                    },
                    risk = RiskLevel.HIGH,
                    summaryAr = "تجهيز رسالة واتساب (يتطلب البصمة)"
                )
            )
            replies.add("جهزت مسودة رسالة واتساب، محتاج تأكيدك بالبصمة قبل فتحها.")
        }

        // Email draft
        if (listOf("ايميل", "إيميل", "بريد", "email").any { it in lower }) {
            val to = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.-]+").find(cleanText)?.value.orEmpty()
            actions.add(
                AgentAction(
                    tool = "email.compose",
                    params = buildJsonObject {
                        put("to", to)
                        put("subject", "رسالة من مساعدك الصوتي")
                        put("body", cleanText)
                    },
                    risk = RiskLevel.HIGH,
                    summaryAr = "تجهيز مسودة بريد إلكتروني (يتطلب البصمة)"
                )
            )
            replies.add("جهزت مسودة الإيميل، محتاج تأكيدك بالبصمة قبل فتح تطبيق البريد.")
        }

        // Maps navigation
        if (listOf("وصلني", "طريق", "اتجاهات", "navigate", "route to").any { it in lower }) {
            val dest = cleanText
                .replace(Regex("(وصلني لـ|وصلني|الطريق لـ|اتجاهات لـ|navigate to|route to)", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { "Cairo" }
            actions.add(
                AgentAction(
                    tool = "maps.navigate",
                    params = buildJsonObject { put("destination", dest) },
                    risk = RiskLevel.LOW,
                    summaryAr = "فتح الخرائط إلى $dest"
                )
            )
            replies.add("هفتحلك الخرائط للطريق إلى $dest.")
        }

        // Web search
        if (listOf("ابحث عن", "دور على", "search for").any { it in lower }) {
            val q = cleanText
                .replace(Regex("(ابحث عن|دور على|search for)", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { cleanText }
            actions.add(
                AgentAction(
                    tool = "web.search",
                    params = buildJsonObject { put("query", q) },
                    risk = RiskLevel.LOW,
                    summaryAr = "بحث عن: $q"
                )
            )
            replies.add("هبحثلك عن: $q.")
        }

        // Open app
        if (actions.isEmpty() && listOf("افتح", "شغل", "open").any { it in lower }) {
            val match = appAliases.firstOrNull { (alias, _) -> alias in lower }
            if (match != null) {
                actions.add(
                    AgentAction(
                        tool = "app.open",
                        params = buildJsonObject { put("app_name", match.second) },
                        risk = RiskLevel.LOW,
                        summaryAr = "فتح تطبيق ${match.second}"
                    )
                )
                replies.add("هفتحلك تطبيق ${match.second}.")
            }
        }

        val maxRisk = actions.maxByOrNull { it.risk.severity }?.risk ?: RiskLevel.LOW
        val reply = if (replies.isNotEmpty()) {
            replies.joinToString(" ")
        } else {
            "جرب تقولي مثلاً: «شغل الفلاش» أو «اضبط منبه الساعة ٧ ونص الصبح» أو «افتح يوتيوب» أو «افتح لوحة الواي فاي»."
        }

        return CommandResponse(
            requestId = reqId,
            provider = "on-device",
            transcript = cleanText,
            replyAr = reply,
            safetyFlags = SafetyFlags(
                needsConfirmation = maxRisk != RiskLevel.LOW,
                riskLevel = maxRisk,
                blocked = false
            ),
            actions = actions
        )
    }

    private fun extractTime(lower: String, defaultHour: Int): Pair<Int, Int> {
        val m = Regex("(\\d{1,2})(?::(\\d{2}))?").find(lower)
        var hour = m?.groupValues?.get(1)?.toIntOrNull() ?: defaultHour
        var minutes = m?.groupValues?.get(2)?.takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
        if ("ونص" in lower && (m == null || m.groupValues[2].isEmpty())) {
            minutes = 30
        } else if ("وربع" in lower && (m == null || m.groupValues[2].isEmpty())) {
            minutes = 15
        }
        val isPm = listOf("بليل", "مساء", "مساءً", "pm", "العصر", "المغرب").any { it in lower }
        val isAm = listOf("الصبح", "صباح", "صباحاً", "am").any { it in lower }
        if (isPm && hour in 1..11) {
            hour += 12
        } else if (isAm && hour == 12) {
            hour = 0
        }
        return hour.coerceIn(0, 23) to minutes.coerceIn(0, 59)
    }

    private fun extractDurationSeconds(lower: String): Int {
        val value = Regex("(\\d+)").find(lower)?.value?.toIntOrNull() ?: 60
        return when {
            listOf("ساعة", "ساعات", "hour").any { it in lower } -> (value * 3600).coerceIn(1, 86400)
            listOf("دقيقة", "دقائق", "دقايق", "minute", "min").any { it in lower } -> (value * 60).coerceIn(1, 86400)
            else -> value.coerceIn(1, 86400)
        }
    }
}
