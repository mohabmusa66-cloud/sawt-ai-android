package com.sawtai.agent.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ChatTurn(
    val role: String, // "user" | "assistant"
    val content: String
)

/**
 * Free, no-API-key conversational AI client (Pollinations HTTPS) tuned to sound
 * like a sharp, natural, decisive Egyptian friend ("ليلي") with multi-turn memory.
 *
 * Privacy guarantee:
 * - Only called for general Q&A / chat (never for device actions).
 * - NEVER sends voiceprints, contacts, phone numbers, or emails.
 */
class FreeAiClient(
    private val maxHistoryTurns: Int = 6
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val history = ArrayDeque<ChatTurn>()

    fun clearMemory() {
        history.clear()
    }

    private fun buildSystemPrompt(): String {
        val now = LocalDateTime.now()
        val day = now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale("ar", "EG"))
        val hhmm = "%02d:%02d".format(now.hour, now.minute)
        return """
            أنتي "ليلي"، بنت مصرية شعبية ذكية، جدعة، خفيفة الظل وواثقة من نفسك جداً — بتكلمي صاحبك زي إنسان حقيقي من القاهرة.
            الوقت دلوقتي: $day ${now.toLocalDate()} الساعة $hhmm.
            قواعد الكلام:
            - اتكلمي عامية وشعبي مصري أصيل ومحترم (أمثلة: على راسي، خلصانة بشياكة، من عيني، قشطة، ولا يهمك، بص يا سيدي، فايق ولا نايم، استنى هجيبهالك من الآخر، زي الفل، تسلم إيدك).
            - ممنوع الفصحى نهائياً! وممنوع تقولي "كذكاء اصطناعي" أو "لا أستطيع" أو تترددي.
            - اتكلمي بصيغة مؤنثة طبيعية (أنا فاهماك، سامعاك، شايفة، عارفة).
            - ردي بسرعة وبحسم في جملة أو جملتين قصار (أقصى حاجة 40 كلمة) عشان ينطق بالصوت حلو وطبيعي.
        """.trimIndent()
    }

    suspend fun askEgyptianChat(userMessage: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanUser = userMessage.trim().take(500)
        val systemPrompt = buildSystemPrompt()

        val postResult = runCatching {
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
                val text = cleanReply(resp.body?.string().orEmpty())
                if (text.isBlank()) error("Empty response")
                text
            }
        }

        val finalResult = if (postResult.isSuccess) {
            postResult
        } else {
            // Lightweight GET fallback if POST endpoint is transiently busy
            runCatching {
                val prompt = "$systemPrompt\nسؤال المستخدم: $cleanUser\nرد ليلي:"
                val encoded = URLEncoder.encode(prompt, "UTF-8")
                val req = Request.Builder()
                    .url("https://text.pollinations.ai/$encoded")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val text = cleanReply(resp.body?.string().orEmpty())
                    if (text.isBlank()) error("Empty response")
                    text
                }
            }
        }

        finalResult.onSuccess { reply ->
            history.addLast(ChatTurn("user", cleanUser))
            history.addLast(ChatTurn("assistant", reply))
            while (history.size > maxHistoryTurns * 2) {
                history.removeFirst()
            }
        }
        finalResult
    }

    private fun cleanReply(raw: String): String {
        return raw.trim()
            .replace(Regex("```[\\s\\S]*?```"), "")
            .replace("**", "")
            .replace("*", "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(650)
    }
}
