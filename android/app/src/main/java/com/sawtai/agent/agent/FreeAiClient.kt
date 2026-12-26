package com.sawtai.agent.agent

import com.sawtai.agent.model.AgentAction
import com.sawtai.agent.model.CommandResponse
import com.sawtai.agent.model.RiskLevel
import com.sawtai.agent.model.SafetyFlags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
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

/**
 * Online-first Egyptian AI brain (Pollinations HTTPS, no API key needed):
 * - Understands natural everyday Cairo Egyptian and maps indirect/complex requests to real
 *   Android device actions via structured JSON tool-calling.
 * - Answers general questions concisely in natural warm Cairo Egyptian (no Fusha, no cringey slang).
 */
class FreeAiClient(
    private val maxHistoryTurns: Int = 6
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(7, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }
    private val history = ArrayDeque<ChatTurn>()

    fun clearMemory() {
        history.clear()
    }

    private fun buildToolPrompt(friendContext: String): String {
        val now = LocalDateTime.now()
        val day = now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale("ar", "EG"))
        val hhmm = "%02d:%02d".format(now.hour, now.minute)
        val memoryLine = if (friendContext.isNotBlank()) "\nاللي تعرفيه عن صاحبك: $friendContext" else ""
        return """
            أنتي "ليلي"، مساعدة وصديقة مصرية حقيقية بتتكلم عامية قاهرية طبيعية ومختصرة جداً (بدون فصحى وبدون مبالغة شعبية).$memoryLine
            الوقت: $day ${now.toLocalDate()} $hhmm.
            مهمتك: افهمي طلب المستخدم وردّي بصيغة JSON فقط بدون أي كلام برا الـ JSON:
            {"reply": "رد مصري مختصر جداً في جملة واحدة (أقصى 22 كلمة)", "actions": [{"tool": "...", "params": {...}, "summary_ar": "..."}]}
            لو الطلب دردشة أو سؤال عام، خلي "actions": [].
            لو الطلب أمر على الموبايل، اختاري من الأدوات دي بس:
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
            تأكدي أن الـ reply عامية مصرية طبيعية ومؤنثة (أنا سامعاك، فتحتلك، حاضر) ومختصرة أوي.
        """.trimIndent()
    }

    suspend fun understandAndActOnline(
        userMessage: String,
        friendContext: String = "",
        openAiApiKey: String = ""
    ): Result<CommandResponse> = withContext(Dispatchers.IO) {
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

        val cleanKey = openAiApiKey.trim()
        val rawRes: Result<String> = if (cleanKey.isNotBlank()) {
            try {
                val body = buildJsonObject {
                    put("model", "gpt-4o-mini")
                    put("messages", messagesArray)
                    put("temperature", 0.5)
                }.toString()
                val req = Request.Builder()
                    .url("https://api.openai.com/v1/chat/completions")
                    .header("Authorization", "Bearer $cleanKey")
                    .post(body.toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    val content = root["choices"]?.jsonArray?.firstOrNull()
                        ?.jsonObject?.get("message")?.jsonObject
                        ?.get("content")?.jsonPrimitive?.content.orEmpty().trim()
                    if (content.isBlank()) error("Empty GPT response")
                    Result.success(content)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                callPollinationsOpenAi(systemPrompt, cleanUser, messagesArray)
            }
        } else {
            callPollinationsOpenAi(systemPrompt, cleanUser, messagesArray)
        }

        rawRes.map { raw ->
            val response = parseStructuredResponse(cleanUser, raw)
            history.addLast(ChatTurn("user", cleanUser))
            history.addLast(ChatTurn("assistant", response.replyAr))
            while (history.size > maxHistoryTurns * 2) {
                history.removeFirst()
            }
            response
        }
    }

    private fun callPollinationsOpenAi(
        systemPrompt: String,
        cleanUser: String,
        messagesArray: kotlinx.serialization.json.JsonArray
    ): Result<String> {
        return try {
            val body = buildJsonObject {
                put("messages", messagesArray)
                put("model", "openai")
                put("private", true)
            }.toString()

            val req = Request.Builder()
                .url("https://text.pollinations.ai/")
                .post(body.toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val text = resp.body?.string().orEmpty().trim()
                if (text.isBlank()) error("Empty response")
                Result.success(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            try {
                val prompt = "$systemPrompt\nالمستخدم: $cleanUser"
                val encoded = URLEncoder.encode(prompt, "UTF-8")
                val req = Request.Builder()
                    .url("https://text.pollinations.ai/$encoded")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val text = resp.body?.string().orEmpty().trim()
                    if (text.isBlank()) error("Empty response")
                    Result.success(text)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e2: Exception) {
                Result.failure(e2)
            }
        }
    }

    suspend fun askEgyptianChat(
        userMessage: String,
        friendContext: String = "",
        openAiApiKey: String = ""
    ): Result<String> =
        understandAndActOnline(userMessage, friendContext, openAiApiKey).map { it.replyAr }

    internal fun parseStructuredResponse(transcript: String, raw: String): CommandResponse {
        val reqId = "ai_${UUID.randomUUID().toString().take(10)}"
        val jsonCandidate = extractJsonObject(raw)
        if (jsonCandidate != null) {
            val parsed = runCatching {
                val root = json.parseToJsonElement(jsonCandidate).jsonObject
                val reply = cleanReply(root["reply"]?.jsonPrimitive?.content.orEmpty())
                    .ifBlank { "حاضر." }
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
                    provider = "free-ai-online",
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

        // Graceful fallback if model answered in plain text
        return CommandResponse(
            requestId = reqId,
            provider = "free-ai-online",
            transcript = transcript,
            replyAr = cleanReply(raw).ifBlank { "حاضر، قولي عايز إيه تاني؟" },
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
