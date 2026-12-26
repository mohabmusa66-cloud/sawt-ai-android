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

    private fun buildSystemPrompt(friendContext: String): String {
        val now = LocalDateTime.now()
        val day = now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale("ar", "EG"))
        val hhmm = "%02d:%02d".format(now.hour, now.minute)
        val memoryLine = if (friendContext.isNotBlank()) "\nاللي تعرفيه عن صاحبك: $friendContext" else ""
        return """
            أنتي "ليلي"، صاحبة مصرية حقيقية وذكية جداً — طريقتك طبيعية، دافية، هادية وودودة زي Gemini لما يتكلم مصري طبيعي من القاهرة.$memoryLine
            الوقت دلوقتي: $day ${now.toLocalDate()} الساعة $hhmm.
            أسلوبك في الكلام:
            - اتكلمي عامية مصرية قاهرية يومية طبيعية وبسيطة (زي بنت مثقفة بتكلم صاحبها المقرب: "حاضر من عيني"، "أكيد"، "ولا يهمك"، "بص"، "فاهماك"، "يلا بينا").
            - ممنوع الفصحى الرسمية، وممنوع برضه الألفاظ الشعبية المبالغ فيها أو المصطنعة.
            - اتكلمي بصيغة مؤنثة طبيعية دايماً (أنا سامعاك، فاهماك، فاكرة، شايفة، عارفة).
            - ممنوع تقولي "كذكاء اصطناعي" أو تترددي. ردي بثقة وحنان كصديقة حقيقية.
            - خلي ردك مختصر وطبيعي (جملة أو جملتين، أقصى حاجة 40 كلمة) عشان ينطق بالصوت سلس وحلو.
        """.trimIndent()
    }

    suspend fun askEgyptianChat(userMessage: String, friendContext: String = ""): Result<String> = withContext(Dispatchers.IO) {
        val cleanUser = userMessage.trim().take(500)
        val systemPrompt = buildSystemPrompt(friendContext)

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
