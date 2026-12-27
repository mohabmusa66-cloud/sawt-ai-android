package com.sawtai.agent.agent

import com.sawtai.agent.model.AgentAction
import com.sawtai.agent.model.CommandResponse
import com.sawtai.agent.model.RiskLevel
import com.sawtai.agent.model.SafetyFlags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class ChatTurn(
    val role: String, // "user" | "assistant"
    val content: String
)

enum class SmartProviderKind(val labelAr: String) {
    GROQ("Groq (مجاني وسريع)"),
    GEMINI("Google Gemini"),
    OPENROUTER("OpenRouter"),
    OPENAI("OpenAI GPT"),
    POLLINATIONS("الوضع التلقائي المجاني")
}

data class OnlineAiOutcome(
    val response: CommandResponse?,
    val isRealNetworkFailure: Boolean,
    val errorSummary: String = ""
)

/**
 * Fluent Cairo Egyptian AI brain & command router.
 *
 * Supports official API keys stored encrypted on-device:
 * - Groq (`gsk_...`, free tier at console.groq.com, Llama 3.3 70B)
 * - Google Gemini (`AIza...`, free tier at aistudio.google.com)
 * - OpenRouter (`sk-or-...`)
 * - OpenAI (`sk-...`, gpt-4o-mini)
 * Falls back gracefully to free public endpoints when no key is configured,
 * and distinguishes real network loss from upstream HTTP 402/429/503 throttling.
 */
class FreeAiClient(
    private val maxHistoryTurns: Int = 6
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .writeTimeout(7, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }
    private val history = ArrayDeque<ChatTurn>()

    fun clearMemory() {
        history.clear()
    }

    internal fun detectProvider(apiKey: String): SmartProviderKind {
        val k = apiKey.trim()
        return when {
            k.startsWith("gsk_") -> SmartProviderKind.GROQ
            k.startsWith("AIza") -> SmartProviderKind.GEMINI
            k.startsWith("sk-or-") -> SmartProviderKind.OPENROUTER
            k.startsWith("sk-") -> SmartProviderKind.OPENAI
            else -> SmartProviderKind.POLLINATIONS
        }
    }

    private fun buildToolPrompt(friendContext: String): String {
        val now = LocalDateTime.now()
        val day = now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale("ar", "EG"))
        val hhmm = "%02d:%02d".format(now.hour, now.minute)
        val memoryLine = if (friendContext.isNotBlank()) "\nمعلوماتك عن صاحبك: $friendContext" else ""
        return """
            أنتي "ليلي"، بنت مصرية من القاهرة بتتكلم عامية مصرية حقيقية وطبيعية 100% بطلاقة (ممنوع الفصحى نهائياً وممنوع كلام الروبوتات).$memoryLine
            الوقت: $day ${now.toLocalDate()} الساعة $hhmm.
            أمثلة توضح أسلوبك بالظبط:
            - "إزيك عاملة إيه؟" -> {"reply": "أهلاً يا صاحبي! أنا زي الفل، إنت أخبارك إيه النهاردة؟", "actions": []}
            - "شغلي حاجة لعمرو دياب" -> {"reply": "من عيني، هشغلك عمرو دياب على يوتيوب دلوقتي.", "actions": [{"tool": "youtube.search", "params": {"query": "عمرو دياب"}, "summary_ar": "تشغيل عمرو دياب"}]}
            - "أنا مخنوق وتعبان شوية" -> {"reply": "يا سيدي سلامتك، خد نفس عميق وروق بالك. تحب ندردش ولا نسمع حاجة تفرفشك؟", "actions": []}
            - "كلم ماما" -> {"reply": "حاضر، هتصل بماما دلوقتي.", "actions": [{"tool": "phone.call", "params": {"contact_name": "ماما"}, "summary_ar": "اتصال بماما"}]}
            - "ابعت لأحمد على الواتس أنا نازل" -> {"reply": "جهزتلك رسالة الواتس لأحمد.", "actions": [{"tool": "message.compose_whatsapp", "params": {"contact_name": "أحمد", "text": "أنا نازل"}, "summary_ar": "واتساب لأحمد"}]}

            رجّعي JSON سليم فقط بدون أي كلام برا الـ JSON:
            {"reply": "رد مصري قاهري طبيعي ومختصر (أقصى 25 كلمة)", "actions": [{"tool": "...", "params": {...}, "summary_ar": "..."}]}
            الأدوات المسموحة للموبايل:
            - app.open {"app_name": "WhatsApp|YouTube|Telegram|Facebook|Messenger|Instagram|TikTok|Maps|Chrome|Calculator|Gmail|Spotify|Uber|Careem|Talabat|InDrive|Camera|Settings|Clock|Contacts|Messages|Photos|Files|Anghami|Shahid|WatchIt|InstaPay|Notes|..."}
            - phone.call {"phone_number": "", "contact_name": ""}
            - message.compose_whatsapp {"phone_number": "", "contact_name": "", "text": ""}
            - message.compose_sms {"phone_number": "", "contact_name": "", "text": ""}
            - email.compose {"to": "", "contact_name": "", "subject": "", "body": ""}
            - youtube.search {"query": ""}
            - web.search {"query": ""}
            - maps.navigate {"destination": ""}
            - media.control {"command": "play_pause|next|previous|stop"}
            - system.toggle_flashlight {"enabled": true}
            - system.set_volume {"mode": "up|down", "level_percent": 50, "stream": "media|ring|alarm"}
            - system.set_ringer_mode {"mode": "silent|vibrate|normal"}
            - system.set_alarm {"hour": 7, "minutes": 0, "label": "منبه"}
            - system.set_timer {"seconds": 60, "label": "تايمر"}
            - system.get_battery {}
            - system.get_time {}
            - system.open_settings_panel {"panel": "wifi|internet|bluetooth|location|display|airplane|volume|battery"}
            - camera.open {"mode": "photo|selfie|video"}
            - calendar.create_event {"title": "", "date": "YYYY-MM-DD", "hour": 10, "minutes": 0}
            - share.text {"text": ""}
            - tts.speak_text {"text": ""}
        """.trimIndent()
    }

    suspend fun understandAndActDetailed(
        userMessage: String,
        friendContext: String = "",
        smartAiKey: String = "",
        openAiFallbackKey: String = ""
    ): OnlineAiOutcome = withContext(Dispatchers.IO) {
        val cleanUser = userMessage.trim().take(500)
        val systemPrompt = buildToolPrompt(friendContext)
        val messagesArray = buildJsonArray {
            add(buildJsonObject {
                put("role", "system")
                put("content", systemPrompt)
            })
            for (turn in history) {
                add(buildJsonObject {
                    put("role", turn.role)
                    put("content", turn.content)
                })
            }
            add(buildJsonObject {
                put("role", "user")
                put("content", cleanUser)
            })
        }

        val activeKey = smartAiKey.trim().ifBlank { openAiFallbackKey.trim() }
        val kind = detectProvider(activeKey)
        var lastRealNetErr = false
        var lastErrMsg = ""

        val rawText: String? = when (kind) {
            SmartProviderKind.GROQ -> try {
                callOpenAiCompatible(
                    url = "https://api.groq.com/openai/v1/chat/completions",
                    apiKey = activeKey,
                    model = "llama-3.3-70b-versatile",
                    messages = messagesArray
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastRealNetErr = true; lastErrMsg = e.localizedMessage.orEmpty(); null
            } catch (e: Exception) {
                lastErrMsg = e.localizedMessage.orEmpty(); null
            }

            SmartProviderKind.GEMINI -> try {
                callGeminiChat(activeKey, systemPrompt, cleanUser)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastRealNetErr = true; lastErrMsg = e.localizedMessage.orEmpty(); null
            } catch (e: Exception) {
                lastErrMsg = e.localizedMessage.orEmpty(); null
            }

            SmartProviderKind.OPENROUTER -> try {
                callOpenAiCompatible(
                    url = "https://openrouter.ai/api/v1/chat/completions",
                    apiKey = activeKey,
                    model = "meta-llama/llama-3.3-70b-instruct:free",
                    messages = messagesArray
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastRealNetErr = true; lastErrMsg = e.localizedMessage.orEmpty(); null
            } catch (e: Exception) {
                lastErrMsg = e.localizedMessage.orEmpty(); null
            }

            SmartProviderKind.OPENAI -> try {
                callOpenAiCompatible(
                    url = "https://api.openai.com/v1/chat/completions",
                    apiKey = activeKey,
                    model = "gpt-4o-mini",
                    messages = messagesArray
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastRealNetErr = true; lastErrMsg = e.localizedMessage.orEmpty(); null
            } catch (e: Exception) {
                lastErrMsg = e.localizedMessage.orEmpty(); null
            }

            SmartProviderKind.POLLINATIONS -> null
        }

        val resolvedText = if (!rawText.isNullOrBlank()) {
            rawText
        } else {
            val pollAttempt = callPollinationsFallback(systemPrompt, cleanUser, messagesArray)
            if (pollAttempt.first != null) {
                pollAttempt.first
            } else {
                lastRealNetErr = lastRealNetErr || pollAttempt.second
                if (lastErrMsg.isBlank()) lastErrMsg = pollAttempt.third
                null
            }
        }

        if (resolvedText.isNullOrBlank()) {
            return@withContext OnlineAiOutcome(
                response = null,
                isRealNetworkFailure = lastRealNetErr,
                errorSummary = lastErrMsg
            )
        }

        val parsed = parseStructuredResponse(cleanUser, resolvedText, kind.name.lowercase())
        history.addLast(ChatTurn("user", cleanUser))
        history.addLast(ChatTurn("assistant", parsed.replyAr))
        while (history.size > maxHistoryTurns * 2) {
            history.removeFirst()
        }
        OnlineAiOutcome(response = parsed, isRealNetworkFailure = false)
    }

    suspend fun understandAndActOnline(
        userMessage: String,
        friendContext: String = "",
        openAiApiKey: String = ""
    ): Result<CommandResponse> {
        val outcome = understandAndActDetailed(userMessage, friendContext, smartAiKey = openAiApiKey)
        return outcome.response?.let { Result.success(it) }
            ?: Result.failure(IllegalStateException(outcome.errorSummary.ifBlank { "AI unavailable" }))
    }

    private fun callOpenAiCompatible(
        url: String,
        apiKey: String,
        model: String,
        messages: JsonArray
    ): String {
        val body = buildJsonObject {
            put("model", model)
            put("messages", messages)
            put("temperature", 0.55)
        }.toString()
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .post(body.toRequestBody(jsonMedia))
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val content = root["choices"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("message")?.jsonObject
                ?.get("content")?.jsonPrimitive?.content.orEmpty().trim()
            if (content.isBlank()) error("Empty LLM response")
            return content
        }
    }

    private fun callGeminiChat(apiKey: String, systemPrompt: String, userMsg: String): String {
        val contents = buildJsonArray {
            for (turn in history) {
                val role = if (turn.role == "assistant") "model" else "user"
                add(buildJsonObject {
                    put("role", role)
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", turn.content) }) })
                })
            }
            add(buildJsonObject {
                put("role", "user")
                put("parts", buildJsonArray { add(buildJsonObject { put("text", userMsg) }) })
            })
        }
        val body = buildJsonObject {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray { add(buildJsonObject { put("text", systemPrompt) }) })
            })
            put("contents", contents)
        }.toString()
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
            .post(body.toRequestBody(jsonMedia))
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val content = root["candidates"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("content")?.jsonObject
                ?.get("parts")?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("text")?.jsonPrimitive?.content.orEmpty().trim()
            if (content.isBlank()) error("Empty Gemini response")
            return content
        }
    }

    private fun callPollinationsFallback(
        systemPrompt: String,
        cleanUser: String,
        messagesArray: JsonArray
    ): Triple<String?, Boolean, String> {
        var realNet = false
        var errMsg = ""
        try {
            val body = buildJsonObject {
                put("messages", messagesArray)
                put("model", "openai-fast")
                put("private", true)
            }.toString()
            val req = Request.Builder()
                .url("https://text.pollinations.ai/")
                .post(body.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val txt = resp.body?.string().orEmpty().trim()
                    if (txt.isNotBlank()) return Triple(txt, false, "")
                } else {
                    errMsg = "HTTP ${resp.code}"
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            realNet = true; errMsg = e.localizedMessage.orEmpty()
        } catch (e: Exception) {
            errMsg = e.localizedMessage.orEmpty()
        }

        try {
            val prompt = "$systemPrompt\nالمستخدم: $cleanUser"
            val encoded = URLEncoder.encode(prompt, "UTF-8")
            val req = Request.Builder().url("https://text.pollinations.ai/$encoded").get().build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val txt = resp.body?.string().orEmpty().trim()
                    if (txt.isNotBlank()) return Triple(txt, false, "")
                } else {
                    errMsg = "HTTP ${resp.code}"
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            realNet = true; errMsg = e.localizedMessage.orEmpty()
        } catch (e: Exception) {
            errMsg = e.localizedMessage.orEmpty()
        }
        return Triple(null, realNet, errMsg)
    }

    internal fun parseStructuredResponse(transcript: String, raw: String, tag: String = "online"): CommandResponse {
        val reqId = "ai_${UUID.randomUUID().toString().take(10)}"
        val jsonCandidate = extractJsonObject(raw)
        if (jsonCandidate != null) {
            val parsed = runCatching {
                val root = json.parseToJsonElement(jsonCandidate).jsonObject
                val reply = cleanReply(root["reply"]?.jsonPrimitive?.content.orEmpty())
                    .ifBlank { "حاضر، من عيني." }
                val actions = root["actions"]?.jsonArray?.mapNotNull { el ->
                    val obj = el.jsonObject
                    val tool = obj["tool"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (tool !in ALLOWED_TOOLS) return@mapNotNull null
                    val params = (obj["params"] as? JsonObject) ?: buildJsonObject { }
                    val summary = obj["summary_ar"]?.jsonPrimitive?.content?.trim().orEmpty()
                        .ifBlank { tool }
                    val risk = RISK_MAP[tool] ?: RiskLevel.LOW
                    AgentAction(
                        tool = tool,
                        params = params,
                        risk = risk,
                        summaryAr = summary
                    )
                }.orEmpty()
                val maxRisk = actions.maxByOrNull { it.risk.severity }?.risk ?: RiskLevel.LOW
                CommandResponse(
                    requestId = reqId,
                    provider = "ai-$tag",
                    transcript = transcript,
                    replyAr = reply,
                    safetyFlags = SafetyFlags(
                        needsConfirmation = maxRisk != RiskLevel.LOW,
                        riskLevel = maxRisk,
                        blocked = false
                    ),
                    actions = actions
                )
            }.getOrNull()
            if (parsed != null) return parsed
        }

        return CommandResponse(
            requestId = reqId,
            provider = "ai-$tag",
            transcript = transcript,
            replyAr = cleanReply(raw).ifBlank { "حاضر، قولي تحب نعمل إيه؟" },
            safetyFlags = SafetyFlags(),
            actions = emptyList()
        )
    }

    private fun extractJsonObject(raw: String): String? {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start >= 0 && end > start) {
            return trimmed.substring(start, end + 1)
        }
        return null
    }

    private fun cleanReply(raw: String): String {
        return raw.trim()
            .replace(Regex("```[\\s\\S]*?```"), "")
            .replace("**", "")
            .replace("*", "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(360)
    }

    companion object {
        private val ALLOWED_TOOLS = setOf(
            "app.open",
            "phone.call",
            "phone.dial",
            "message.compose_whatsapp",
            "message.compose_sms",
            "email.compose",
            "youtube.search",
            "web.search",
            "maps.navigate",
            "media.control",
            "system.toggle_flashlight",
            "system.set_volume",
            "system.set_ringer_mode",
            "system.set_alarm",
            "system.set_timer",
            "system.get_battery",
            "system.get_time",
            "system.open_settings_panel",
            "camera.open",
            "calendar.create_event",
            "share.text",
            "tts.speak_text"
        )

        private val RISK_MAP = mapOf(
            "message.compose_whatsapp" to RiskLevel.HIGH,
            "email.compose" to RiskLevel.HIGH,
            "phone.call" to RiskLevel.MEDIUM,
            "message.compose_sms" to RiskLevel.MEDIUM,
            "calendar.create_event" to RiskLevel.MEDIUM
        )
    }
}
