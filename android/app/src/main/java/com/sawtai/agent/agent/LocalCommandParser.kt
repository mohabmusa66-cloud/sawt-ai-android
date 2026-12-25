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
 * On-device Egyptian Colloquial Arabic & English command parser.
 * Speaks 100% natural Egyptian Arabic (عامية مصرية) — no stiff Fusha!
 */
object LocalCommandParser {
    private val blockedPatterns = listOf(
        Regex("\\b(how to make a bomb|kill yourself|suicide method)\\b", RegexOption.IGNORE_CASE),
        Regex("(طريقة صنع قنبلة|ازاي انتحر|كيف أنتحر)")
    )

    private val appAliases = listOf(
        "واتساب بيزنس" to "WhatsApp Business",
        "يوتيوب" to "YouTube",
        "اليوتيوب" to "YouTube",
        "youtube" to "YouTube",
        "واتساب" to "WhatsApp",
        "الواتساب" to "WhatsApp",
        "واتس" to "WhatsApp",
        "الواتس" to "WhatsApp",
        "whatsapp" to "WhatsApp",
        "تليجرام" to "Telegram",
        "تيليجرام" to "Telegram",
        "telegram" to "Telegram",
        "فيسبوك" to "Facebook",
        "الفيسبوك" to "Facebook",
        "الفيس" to "Facebook",
        "فيس" to "Facebook",
        "facebook" to "Facebook",
        "ماسنجر" to "Messenger",
        "messenger" to "Messenger",
        "انستجرام" to "Instagram",
        "انستا" to "Instagram",
        "الانستا" to "Instagram",
        "instagram" to "Instagram",
        "تيك توك" to "TikTok",
        "tiktok" to "TikTok",
        "الكاميرا" to "Camera",
        "كاميرا" to "Camera",
        "camera" to "Camera",
        "الخرائط" to "Maps",
        "خرائط" to "Maps",
        "جوجل ماب" to "Maps",
        "maps" to "Maps",
        "كروم" to "Chrome",
        "المتصفح" to "Chrome",
        "chrome" to "Chrome",
        "الآلة الحاسبة" to "Calculator",
        "الة حاسبة" to "Calculator",
        "الحاسبة" to "Calculator",
        "حاسبة" to "Calculator",
        "calculator" to "Calculator",
        "جيميل" to "Gmail",
        "gmail" to "Gmail",
        "سبوتيفاي" to "Spotify",
        "spotify" to "Spotify",
        "اوبر" to "Uber",
        "أوبر" to "Uber",
        "uber" to "Uber",
        "كريم" to "Careem",
        "طلبات" to "Talabat",
        "اندرايف" to "InDrive",
        "بلاي ستور" to "PlayStore",
        "المتجر" to "PlayStore",
        "جوجل بلاي" to "PlayStore",
        "الصور" to "Photos",
        "الجاليري" to "Gallery",
        "المعرض" to "Gallery",
        "الاعدادات" to "Settings",
        "الإعدادات" to "Settings",
        "الضبط" to "Settings",
        "الاسماء" to "Contacts",
        "الأسماء" to "Contacts",
        "جهات الاتصال" to "Contacts",
        "الرسائل" to "Messages",
        "الساعة" to "Clock",
        "الملفات" to "Files"
    )

    fun parse(rawText: String, today: LocalDate = LocalDate.now()): CommandResponse {
        val stripped = com.sawtai.agent.voice.LaylaWakeWords.stripLeadingWakeWord(rawText.trim())
        val cleanText = ActionExecutor.normalizeDigits(stripped)
        val reqId = "loc_${UUID.randomUUID().toString().take(10)}"

        if (blockedPatterns.any { it.containsMatchIn(cleanText) }) {
            val reason = "معلش، مش هقدر أساعدك في حاجة زي دي."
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

        // Warm natural Egyptian small-talk for Layla when no device command is given
        if (lower in setOf("ليلي", "ليلى", "يا ليلي", "يا ليلى", "ليلا", "layla", "هيلو ليلي", "هاي ليلي")) {
            return CommandResponse(
                requestId = reqId,
                provider = "on-device",
                transcript = cleanText,
                replyAr = "أهلاً يا فندم، سامعاك! قولّي أعملك إيه؟",
                safetyFlags = SafetyFlags(),
                actions = emptyList()
            )
        }
        if (listOf("ازيك", "إزيك", "عامله ايه", "عاملة إيه", "اخبارك", "أخبارك").any { it in lower } && lower.length <= 28) {
            return CommandResponse(
                requestId = reqId,
                provider = "on-device",
                transcript = cleanText,
                replyAr = "أنا تمام الحمد لله وزي الفل! إنت عامل إيه؟ قولّي أساعدك بإيه.",
                safetyFlags = SafetyFlags(),
                actions = emptyList()
            )
        }
        if (listOf("صباح الخير", "صباح الفل", "صباح النور").any { it in lower } && lower.length <= 24) {
            return CommandResponse(
                requestId = reqId,
                provider = "on-device",
                transcript = cleanText,
                replyAr = "صباح الفل والياسمين عليك! يومك جميل إن شاء الله.",
                safetyFlags = SafetyFlags(),
                actions = emptyList()
            )
        }
        if (listOf("مساء الخير", "مساء الفل", "مساء النور").any { it in lower } && lower.length <= 24) {
            return CommandResponse(
                requestId = reqId,
                provider = "on-device",
                transcript = cleanText,
                replyAr = "مساء الورد عليك! تحب أعملك إيه دلوقتي؟",
                safetyFlags = SafetyFlags(),
                actions = emptyList()
            )
        }
        if (listOf("شكرا", "شكراً", "تسلمي", "متشكر", "الله يخليكي").any { it in lower } && lower.length <= 24) {
            return CommandResponse(
                requestId = reqId,
                provider = "on-device",
                transcript = cleanText,
                replyAr = "العفو يا فندم، عنيا ليك في أي وقت!",
                safetyFlags = SafetyFlags(),
                actions = emptyList()
            )
        }
        if (listOf("اسمك ايه", "اسمك إيه", "انتي مين", "إنتي مين", "مين انتي").any { it in lower } && lower.length <= 24) {
            return CommandResponse(
                requestId = reqId,
                provider = "on-device",
                transcript = cleanText,
                replyAr = "أنا ليلي، مساعدتك الشخصية على الموبايل! ناديني بـ «يا ليلي» وأنا تحت أمرك.",
                safetyFlags = SafetyFlags(),
                actions = emptyList()
            )
        }

        // 1. WhatsApp message (natural Egyptian phrasings — number OR contact name!)
        val waParsed = tryParseWhatsApp(cleanText)
        if (waParsed != null) {
            val (phone, contactName, messageBody) = waParsed
            actions.add(
                AgentAction(
                    tool = "message.compose_whatsapp",
                    params = buildJsonObject {
                        put("phone_number", phone)
                        put("contact_name", contactName)
                        put("text", messageBody)
                    },
                    risk = RiskLevel.HIGH,
                    summaryAr = if (contactName.isNotBlank()) "رسالة واتس لـ $contactName: $messageBody"
                    else "رسالة واتس لـ $phone: $messageBody"
                )
            )
            replies.add(
                if (contactName.isNotBlank()) "حاضر، جهزتلك رسالة واتس لـ $contactName."
                else "حاضر، جهزتلك رسالة الواتس."
            )
        }

        // 2. SMS draft
        val smsParsed = if (waParsed == null) tryParseSms(cleanText) else null
        if (smsParsed != null) {
            val (phone, contactName, messageBody) = smsParsed
            actions.add(
                AgentAction(
                    tool = "message.compose_sms",
                    params = buildJsonObject {
                        put("phone_number", phone)
                        put("contact_name", contactName)
                        put("text", messageBody)
                    },
                    risk = RiskLevel.MEDIUM,
                    summaryAr = if (contactName.isNotBlank()) "رسالة SMS لـ $contactName" else "رسالة SMS لـ $phone"
                )
            )
            replies.add("تمام، جهزتلك رسالة الـ SMS.")
        }

        // 3. Phone call (by phone number OR contact name!)
        if (waParsed == null && smsParsed == null) {
            val callParsed = tryParsePhoneCall(cleanText)
            if (callParsed != null) {
                val (number, contactName) = callParsed
                actions.add(
                    AgentAction(
                        tool = "phone.call",
                        params = buildJsonObject {
                            put("phone_number", number)
                            put("contact_name", contactName)
                        },
                        risk = RiskLevel.MEDIUM,
                        summaryAr = if (contactName.isNotBlank()) "مكالمة لـ $contactName" else "مكالمة لـ $number"
                    )
                )
                replies.add(
                    if (contactName.isNotBlank()) "ثواني، هكلملك $contactName."
                    else "ثواني، هكلملك الرقم $number."
                )
            }
        }

        // 4. Flashlight
        if (listOf("فلاش", "كشاف", "ولع الفلاش", "ولّع الفلاش", "نور الكشاف", "flashlight", "torch").any { it in lower } &&
            !lower.contains("منور")
        ) {
            val turnOff = listOf("اقفل", "اطفي", "طفي", "off", "stop").any { it in lower }
            val enabled = !turnOff
            actions.add(
                AgentAction(
                    tool = "system.toggle_flashlight",
                    params = buildJsonObject { put("enabled", enabled) },
                    risk = RiskLevel.LOW,
                    summaryAr = if (enabled) "تشغيل الفلاش" else "تقفيل الفلاش"
                )
            )
            replies.add(if (enabled) "حاضر، ولّعتلك الفلاش." else "تمام، طفيت الفلاش.")
        }

        // 5. Battery status
        if (listOf("بطارية", "البطارية", "البطاريه", "شحن", "كام في المية", "كام في الميه", "فيها كام", "battery").any { it in lower }) {
            actions.add(
                AgentAction(
                    tool = "system.get_battery",
                    risk = RiskLevel.LOW,
                    summaryAr = "معرفة نسبة البطارية"
                )
            )
            replies.add("ثواني أشوفلك البطارية فيها كام.")
        }

        // 6. Current time / date
        if (listOf("الساعة كام", "الساعه كام", "الدنيا الساعة", "الوقت كام", "تاريخ النهاردة", "النهاردة كام", "what time", "date").any { it in lower }) {
            actions.add(
                AgentAction(
                    tool = "system.get_time",
                    risk = RiskLevel.LOW,
                    summaryAr = "معرفة الوقت والتاريخ"
                )
            )
            replies.add("ثواني أقولك الساعة كام.")
        }

        // 7. Ringer mode (silent / vibrate / normal)
        if (listOf("صامت", "سايلنت", "silent", "اسكت", "اكتم", "mute").any { it in lower } && "فيديو" !in lower) {
            actions.add(
                AgentAction(
                    tool = "system.set_ringer_mode",
                    params = buildJsonObject { put("mode", "silent") },
                    risk = RiskLevel.LOW,
                    summaryAr = "تحويل الموبايل لصامت"
                )
            )
            replies.add("حاضر، عملتلك الموبايل صامت.")
        } else if (listOf("هزاز", "اهتزاز", "فايبريشن", "vibrate").any { it in lower }) {
            actions.add(
                AgentAction(
                    tool = "system.set_ringer_mode",
                    params = buildJsonObject { put("mode", "vibrate") },
                    risk = RiskLevel.LOW,
                    summaryAr = "تحويل الموبايل لهزاز"
                )
            )
            replies.add("تمام، خليتهولك هزاز.")
        } else if (listOf("فك الصامت", "شغل الرنين", "رجع الصوت", "unmute").any { it in lower }) {
            actions.add(
                AgentAction(
                    tool = "system.set_ringer_mode",
                    params = buildJsonObject { put("mode", "normal") },
                    risk = RiskLevel.LOW,
                    summaryAr = "رجوع صوت الرنين عادي"
                )
            )
            replies.add("رجعتلك صوت الرنين عادي.")
        }

        // 8. Alarm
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
            replies.add("حاضر، هظبطلك منبه الساعة $hhmm.")
        }

        // 9. Timer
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
                    summaryAr = "تايمر لمدة $seconds ثانية"
                )
            )
            replies.add("يلا، بدأتلك تايمر $seconds ثانية.")
        }

        // 10. Volume (up / down / max / percentage)
        if (listOf("علي الصوت", "علّي الصوت", "زود الصوت", "volume up").any { it in lower }) {
            actions.add(
                AgentAction(
                    tool = "system.set_volume",
                    params = buildJsonObject {
                        put("mode", "up")
                        put("stream", if ("رنين" in lower) "ring" else "media")
                    },
                    risk = RiskLevel.LOW,
                    summaryAr = "تعلية الصوت"
                )
            )
            replies.add("هعلّيلك الصوت شوية.")
        } else if (listOf("وطي الصوت", "وطّي الصوت", "قلل الصوت", "volume down").any { it in lower }) {
            actions.add(
                AgentAction(
                    tool = "system.set_volume",
                    params = buildJsonObject {
                        put("mode", "down")
                        put("stream", if ("رنين" in lower) "ring" else "media")
                    },
                    risk = RiskLevel.LOW,
                    summaryAr = "توطية الصوت"
                )
            )
            replies.add("هوطّيلك الصوت شوية.")
        } else if (listOf("الصوت", "volume").any { it in lower }) {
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
                        summaryAr = "ظبط الصوت على $level%"
                    )
                )
                replies.add("ظبطتلك الصوت على $level%.")
            }
        }

        // 11. Settings panels
        val panel = when {
            listOf("واي فاي", "الواي فاي", "wifi").any { it in lower } -> "wifi" to "الواي فاي"
            listOf("داتا", "الباقة", "بيانات", "انترنت", "إنترنت", "النت").any { it in lower } -> "internet" to "الإنترنت والداتا"
            listOf("بلوتوث", "bluetooth").any { it in lower } -> "bluetooth" to "البلوتوث"
            listOf("لوكيشن", "gps", "الموقع").any { it in lower } -> "location" to "الموقع"
            listOf("سطوع", "الشاشة", "brightness", "display").any { it in lower } -> "display" to "الشاشة والسطوع"
            listOf("وضع الطيران", "طيران", "airplane").any { it in lower } -> "airplane" to "وضع الطيران"
            else -> null
        }
        if (panel != null && actions.none { it.tool == "system.open_settings_panel" }) {
            actions.add(
                AgentAction(
                    tool = "system.open_settings_panel",
                    params = buildJsonObject { put("panel", panel.first) },
                    risk = RiskLevel.LOW,
                    summaryAr = "فتح إعدادات ${panel.second}"
                )
            )
            replies.add("فتحتلك إعدادات ${panel.second}.")
        }

        // 12. Calendar event
        if (listOf("تقويم", "اجتماع", "موعد", "معاد", "فكرني", "calendar", "meeting").any { it in lower }) {
            val (hour, minutes) = extractTime(lower, defaultHour = 10)
            val date = if (listOf("بكرة", "بكره", "tomorrow").any { it in lower }) {
                today.plusDays(1)
            } else {
                today
            }
            val title = when {
                "اجتماع" in lower -> "اجتماع"
                "فكرني" in lower -> cleanText.substringAfter("فكرني").trim().take(60).ifBlank { "تذكير" }
                else -> "معاد"
            }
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
                    summaryAr = "إضافة «$title» يوم $dateStr الساعة $hhmm"
                )
            )
            replies.add("جهزتلك معاد «$title» في التقويم يوم $dateStr الساعة $hhmm.")
        }

        // 13. Email draft
        if (listOf("ايميل", "إيميل", "بريد", "email").any { it in lower }) {
            val to = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.-]+").find(cleanText)?.value.orEmpty()
            actions.add(
                AgentAction(
                    tool = "email.compose",
                    params = buildJsonObject {
                        put("to", to)
                        put("subject", "رسالة من صوت AI")
                        put("body", cleanText)
                    },
                    risk = RiskLevel.HIGH,
                    summaryAr = "تجهيز إيميل"
                )
            )
            replies.add("جهزتلك مسودة الإيميل.")
        }

        // 14. Camera modes (selfie / video / photo)
        if (listOf("صور فيديو", "فيديو", "سيلفي", "selfie", "صورني").any { it in lower } &&
            "يوتيوب" !in lower
        ) {
            val mode = when {
                "فيديو" in lower -> "video"
                "سيلفي" in lower || "selfie" in lower || "صورني" in lower -> "selfie"
                else -> "photo"
            }
            actions.add(
                AgentAction(
                    tool = "camera.open",
                    params = buildJsonObject { put("mode", mode) },
                    risk = RiskLevel.LOW,
                    summaryAr = if (mode == "selfie") "فتح الكاميرا السيلفي" else "فتح كاميرا الفيديو"
                )
            )
            replies.add(if (mode == "selfie") "بفتحلك السيلفي يلا!" else "بفتحلك كاميرا الفيديو.")
        }

        // 15. YouTube search/play
        if (actions.isEmpty() && listOf("على يوتيوب", "علي يوتيوب", "في يوتيوب", "يوتيوب عن", "youtube").any { it in lower } &&
            !Regex("^(افتح|شغل)\\s+(يوتيوب|اليوتيوب|youtube)$").matches(lower)
        ) {
            val q = cleanText
                .replace(Regex("(شغل|افتح|ابحث|دور|في يوتيوب|على يوتيوب|علي يوتيوب|يوتيوب عن|يوتيوب|عن|play|on youtube|youtube)", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .ifBlank { cleanText }
            actions.add(
                AgentAction(
                    tool = "youtube.search",
                    params = buildJsonObject { put("query", q) },
                    risk = RiskLevel.LOW,
                    summaryAr = "تشغيل على يوتيوب: $q"
                )
            )
            replies.add("بدورلك على «$q» في يوتيوب.")
        }

        // 16. Maps navigation
        if (listOf("وصلني", "طريق", "اتجاهات", "اروح", "أروح", "navigate", "route to").any { it in lower }) {
            val dest = cleanText
                .replace(Regex("(وصلني لـ|وصلني ل|وصلني|الطريق لـ|الطريق ل|ازاي اروح|أروح|اتجاهات لـ|navigate to|route to)", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { "القاهرة" }
            actions.add(
                AgentAction(
                    tool = "maps.navigate",
                    params = buildJsonObject { put("destination", dest) },
                    risk = RiskLevel.LOW,
                    summaryAr = "فتح الخرائط لـ $dest"
                )
            )
            replies.add("بفتحلك الخرائط للطريق لـ $dest.")
        }

        // 17. Share text
        if (actions.isEmpty() && listOf("شارك", "شير", "share").any { it in lower }) {
            val txt = cleanText.replace(Regex("^(شارك|شير|share)\\s*", RegexOption.IGNORE_CASE), "").trim()
            if (txt.isNotBlank()) {
                actions.add(
                    AgentAction(
                        tool = "share.text",
                        params = buildJsonObject { put("text", txt) },
                        risk = RiskLevel.LOW,
                        summaryAr = "مشاركة نص"
                    )
                )
                replies.add("فتحتلك قايمة المشاركة.")
            }
        }

        // 18. Web search
        if (actions.isEmpty() && listOf("ابحث عن", "دور على", "دور علي", "قولي عن", "search for").any { it in lower }) {
            val q = cleanText
                .replace(Regex("(ابحث عن|دور على|دور علي|قولي عن|search for)", RegexOption.IGNORE_CASE), "")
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
            replies.add("بدورلك على «$q».")
        }

        // 19. Open app
        if (actions.isEmpty() && listOf("افتح", "شغل", "هات", "open").any { it in lower }) {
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
                replies.add("بفتحلك ${match.second}.")
            }
        }

        val maxRisk = actions.maxByOrNull { it.risk.severity }?.risk ?: RiskLevel.LOW
        val reply = if (replies.isNotEmpty()) {
            replies.joinToString(" ")
        } else {
            "مش فاهماك أوي، جرب تقولها بطريقة تانية زي: «اتصل بمحمد»، «ابعت لمحمد على الواتس قوله إزيك»، «ولّع الفلاش»، «البطارية كام؟»، أو اسألني أي سؤال!"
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

    private fun tryParseWhatsApp(text: String): Triple<String, String, String>? {
        val lower = text.lowercase()
        val hasWaKeyword = listOf("واتس", "واتساب", "whatsapp").any { it in lower }
        if (!hasWaKeyword) return null

        val hasSendVerb = listOf("ابعت", "بعت", "ابعث", "ارسل", "أرسل", "قول", "ابعتل", "send", "message", "msg", "رسالة", "رساله").any { it in lower }
        if (!hasSendVerb) return null

        val numMatch = Regex("(\\+?\\d[\\d\\s-]{7,18})").find(text)
        val phone = numMatch?.value?.replace(Regex("[\\s-]"), "").orEmpty()

        // Split message text after "قوله / قولها / تقوله / نصها / :"
        val msgMarker = Regex("(?:قوله|قولها|قولهم|وقوله|وقولها|تقوله|رسالة|رساله|مكتوب فيها|نصها|:)\\s+(.+)$")
        val afterMarker = msgMarker.find(text)?.groupValues?.get(1)?.trim()

        var contactName = ""
        var messageBody = afterMarker.orEmpty()

        if (phone.isBlank()) {
            // Try common patterns:
            // "ابعت لمحمد على الواتس قوله إزيك"
            // "ابعت رسالة واتس لأحمد أنا جاي"
            // "قول لماما على الواتس إني وصلت"
            val patterns = listOf(
                Regex("(?:ابعت|بعت|ابعث|ارسل|أرسل|قول)\\s+(?:رسالة|رساله)?\\s*(?:على|علي)?\\s*(?:الواتساب|الواتس|واتساب|واتس)?\\s*(?:لـ|ل|الى|إلى|على|علي)\\s*([^:،,]+?)(?:\\s+(?:على|علي)?\\s*(?:الواتساب|الواتس|واتساب|واتس)|\\s+(?:قوله|قولها|وقوله|تقوله|إني|اني|إنه|انه|إن|ان)|$)"),
                Regex("(?:واتساب|واتس|الواتس|الواتساب)\\s*(?:لـ|ل|الى|إلى)\\s*(\\S+(?:\\s+\\S+)?)")
            )
            for (pat in patterns) {
                val m = pat.find(text)
                if (m != null) {
                    val candidate = ContactResolver.cleanSpokenContactName(
                        m.groupValues[1]
                            .replace(Regex("(على|علي|الواتس|الواتساب|واتس|واتساب|رسالة|رساله|قوله|قولها)"), " ")
                            .replace(Regex("\\s+"), " ")
                            .trim()
                    )
                    if (candidate.isNotBlank() && candidate.length <= 40) {
                        contactName = candidate
                        break
                    }
                }
            }
        }

        if (messageBody.isBlank()) {
            val cleaned = if (numMatch != null) text.substringAfter(numMatch.value).trim() else ""
            messageBody = cleaned.ifBlank {
                if (contactName.isNotBlank()) {
                    text.substringAfter(contactName)
                        .replace(Regex("^\\s*(?:على|علي)?\\s*(?:الواتساب|الواتس|واتساب|واتس)?\\s*(?:قوله|قولها|وقوله)?\\s*"), "")
                        .trim()
                } else {
                    ""
                }
            }
        }

        if (messageBody.isBlank()) {
            messageBody = "السلام عليكم"
        }

        if (phone.isBlank() && contactName.isBlank()) return null
        return Triple(phone, contactName, messageBody)
    }

    private fun tryParseSms(text: String): Triple<String, String, String>? {
        val lower = text.lowercase()
        val hasSms = listOf("sms", "رسالة نصية", "رساله نصيه", "رسالة عادية").any { it in lower }
        if (!hasSms) return null
        val numMatch = Regex("(\\+?\\d[\\d\\s-]{7,18})").find(text)
        val phone = numMatch?.value?.replace(Regex("[\\s-]"), "").orEmpty()
        val msg = Regex("(?:قوله|قولها|نصها|:)\\s+(.+)$").find(text)?.groupValues?.get(1)?.trim() ?: text
        val contact = if (phone.isBlank()) {
            Regex("(?:لـ|ل|الى|إلى)\\s*([^:،,]+?)(?:\\s+(?:قوله|قولها|نصها)|$)").find(text)?.groupValues?.get(1)
                ?.let { ContactResolver.cleanSpokenContactName(it) }.orEmpty()
        } else ""
        if (phone.isBlank() && contact.isBlank()) return null
        return Triple(phone, contact, msg)
    }

    private fun tryParsePhoneCall(text: String): Pair<String, String>? {
        val callPattern = Regex("^(?:لو سمحت|يا مساعد|ممكن|عايز|عاوز|ابغا|يلا)?\\s*(?:اتصل|أتصل|تصل|كلم|كلّم|رن|رِن|اطلب|call|dial)\\s*(?:بـ|ب|على|علي|لـ|ل)?\\s*(.+)$", RegexOption.IGNORE_CASE)
        val match = callPattern.find(text.trim()) ?: return null
        val target = match.groupValues[1].trim()
        if (target.isBlank()) return null

        val numMatch = Regex("(\\+?\\d[\\d\\s-]{4,18})").find(target)
        if (numMatch != null) {
            return numMatch.value.replace(Regex("[\\s-]"), "") to ""
        }
        val cleanName = ContactResolver.cleanSpokenContactName(
            target.replace(Regex("(دلوقتي|من فضلك|لو سمحت|بسرعة|على الموبايل|علي الموبايل)"), "").trim()
        )
        return if (cleanName.isNotBlank()) "" to cleanName else null
    }

    private fun extractTime(lower: String, defaultHour: Int): Pair<Int, Int> {
        val m = Regex("(\\d{1,2})(?::(\\d{2}))?").find(lower)
        var hour = m?.groupValues?.get(1)?.toIntOrNull() ?: defaultHour
        var minutes = m?.groupValues?.get(2)?.takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
        val noExplicitMin = m == null || m.groupValues[2].isEmpty()
        if (noExplicitMin) {
            when {
                "ونص" in lower -> minutes = 30
                "وربع" in lower -> minutes = 15
                "إلا ربع" in lower || "الا ربع" in lower -> { hour -= 1; minutes = 45 }
                "إلا تلت" in lower || "الا تلت" in lower -> { hour -= 1; minutes = 40 }
                "وتلت" in lower -> minutes = 20
            }
        }
        val isPm = listOf("بليل", "مساء", "مساءً", "pm", "العصر", "المغرب", "الضهر").any { it in lower }
        val isAm = listOf("الصبح", "صباح", "صباحاً", "am", "الفجر").any { it in lower }
        if (isPm && hour in 1..11) {
            hour += 12
        } else if (isAm && hour == 12) {
            hour = 0
        }
        return ((hour + 24) % 24) to minutes.coerceIn(0, 59)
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
