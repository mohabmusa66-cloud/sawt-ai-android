package com.sawtai.agent.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
enum class RiskLevel(val severity: Int) {
    LOW(0),
    MEDIUM(1),
    HIGH(2)
}

@Serializable
data class DeviceContext(
    val locale: String = "ar-EG",
    val timezone: String = "Africa/Cairo",
    @SerialName("local_iso_time") val localIsoTime: String? = null,
    @SerialName("installed_apps") val installedApps: List<String> = emptyList()
)

@Serializable
data class TextCommandRequest(
    val text: String,
    @SerialName("device_context") val deviceContext: DeviceContext = DeviceContext()
)

@Serializable
data class AgentAction(
    val tool: String,
    val params: JsonObject = JsonObject(emptyMap()),
    val risk: RiskLevel = RiskLevel.LOW,
    @SerialName("summary_ar") val summaryAr: String = ""
) {
    fun stringParam(key: String, default: String = ""): String {
        val el: JsonElement = params[key] ?: return default
        return el.toString().trim('"')
    }

    fun intParam(key: String, default: Int = 0): Int =
        stringParam(key, default.toString()).toIntOrNull() ?: default

    fun boolParam(key: String, default: Boolean = false): Boolean =
        stringParam(key, default.toString()).equals("true", ignoreCase = true)
}

@Serializable
data class SafetyFlags(
    @SerialName("needs_confirmation") val needsConfirmation: Boolean = false,
    @SerialName("risk_level") val riskLevel: RiskLevel = RiskLevel.LOW,
    val blocked: Boolean = false,
    @SerialName("block_reason") val blockReason: String? = null
)

@Serializable
data class CommandResponse(
    @SerialName("request_id") val requestId: String,
    val provider: String = "unknown",
    val transcript: String = "",
    @SerialName("reply_ar") val replyAr: String = "",
    @SerialName("safety_flags") val safetyFlags: SafetyFlags = SafetyFlags(),
    val actions: List<AgentAction> = emptyList()
)

@Serializable
data class ReportRequest(
    @SerialName("request_id") val requestId: String,
    val reason: String,
    val details: String = "",
    @SerialName("reply_snippet") val replySnippet: String = ""
)

@Serializable
data class ReportResponse(
    @SerialName("report_id") val reportId: String,
    val status: String
)

@Serializable
data class DeleteAccountRequest(
    @SerialName("user_id") val userId: String,
    val reason: String = ""
)

@Serializable
data class DeleteAccountResponse(
    @SerialName("ticket_id") val ticketId: String,
    val status: String,
    @SerialName("message_ar") val messageAr: String
)

@Serializable
data class HistoryEntry(
    val requestId: String,
    val timestampMillis: Long,
    val transcript: String,
    val replyAr: String,
    val riskLevel: RiskLevel,
    val actionSummaries: List<String>,
    val status: String,
    val voiceConfidence: Float? = null
)
