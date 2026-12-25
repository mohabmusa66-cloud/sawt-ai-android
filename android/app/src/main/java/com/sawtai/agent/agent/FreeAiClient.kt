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
import java.util.concurrent.TimeUnit

/**
 * Connects Layla to the free, no-API-key Pollinations text AI server (HTTPS)
 * strictly for conversational Egyptian Arabic chat & general Q&A.
 *
 * Security guarantee:
 * - Only called when the user's message does NOT match a local phone action.
 * - NEVER sends voiceprints, contact names, phone numbers, or emails.
 * - NEVER executes returned text as a device action.
 */
class FreeAiClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val systemPrompt = """
        أنتي "ليلي"، مساعدة شخصية مصرية ذكية، دمك خفيف، محترمة وودودة جداً.
        اتكلمي بالعامية المصرية القاهرية الطبيعية 100% وممنوع تستخدمي فصحى نهائياً.
        استخدمي أسلوب مؤنث (أنا فاهماك، سامعاك، هساعدك، عنيا ليك، مش لاقية، ثواني).
        خلي ردودك قصيرة ومباشرة (جملة أو جملتين، بحد أقصى 40 كلمة) عشان تتنطق بالصوت بسلاسة.
    """.trimIndent()

    suspend fun askEgyptianChat(userMessage: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put(
                    "messages",
                    buildJsonArray {
                        add(buildJsonObject {
                            put("role", "system")
                            put("content", systemPrompt)
                        })
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", userMessage.take(500))
                        })
                    }
                )
            }.toString()

            val req = Request.Builder()
                .url("https://text.pollinations.ai/")
                .post(body.toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val text = resp.body?.string()?.trim().orEmpty()
                if (text.isBlank()) error("Empty response")
                text.take(600)
            }
        }
    }
}
