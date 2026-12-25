package com.sawtai.agent.agent

import com.sawtai.agent.model.CommandResponse
import com.sawtai.agent.model.DeleteAccountRequest
import com.sawtai.agent.model.DeleteAccountResponse
import com.sawtai.agent.model.DeviceContext
import com.sawtai.agent.model.ReportRequest
import com.sawtai.agent.model.ReportResponse
import com.sawtai.agent.model.TextCommandRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Talks exclusively to our Backend Proxy — never directly to LLM providers
 * and never embeds third-party AI API keys inside the APK.
 */
class AgentApiClient(
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val wavMedia = "audio/wav".toMediaType()

    suspend fun sendTextCommand(
        baseUrl: String,
        text: String,
        context: DeviceContext,
        authToken: String = ""
    ): Result<CommandResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(TextCommandRequest(text, context))
            val reqBuilder = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/v1/command/text")
                .post(payload.toRequestBody(jsonMedia))
            if (authToken.isNotBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $authToken")
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code}: ${resp.body?.string().orEmpty()}")
                }
                val body = resp.body?.string() ?: error("Empty response body")
                json.decodeFromString<CommandResponse>(body)
            }
        }
    }

    suspend fun sendAudioCommand(
        baseUrl: String,
        wavBytes: ByteArray,
        context: DeviceContext,
        authToken: String = ""
    ): Result<CommandResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val ctxJson = json.encodeToString(context)
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "audio",
                    "command.wav",
                    wavBytes.toRequestBody(wavMedia)
                )
                .addFormDataPart("device_context", ctxJson)
                .build()

            val reqBuilder = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/v1/command/audio")
                .post(multipart)
            if (authToken.isNotBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $authToken")
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code}: ${resp.body?.string().orEmpty()}")
                }
                val body = resp.body?.string() ?: error("Empty response body")
                json.decodeFromString<CommandResponse>(body)
            }
        }
    }

    suspend fun submitReport(
        baseUrl: String,
        report: ReportRequest,
        authToken: String = ""
    ): Result<ReportResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(report)
            val reqBuilder = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/v1/reports")
                .post(payload.toRequestBody(jsonMedia))
            if (authToken.isNotBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $authToken")
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                json.decodeFromString<ReportResponse>(resp.body?.string() ?: error("Empty"))
            }
        }
    }

    suspend fun requestAccountDeletion(
        baseUrl: String,
        userId: String,
        reason: String = "",
        authToken: String = ""
    ): Result<DeleteAccountResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(DeleteAccountRequest(userId, reason))
            val reqBuilder = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/v1/account/delete")
                .post(payload.toRequestBody(jsonMedia))
            if (authToken.isNotBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $authToken")
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                json.decodeFromString<DeleteAccountResponse>(resp.body?.string() ?: error("Empty"))
            }
        }
    }
}
