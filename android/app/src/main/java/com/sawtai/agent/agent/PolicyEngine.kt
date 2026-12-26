package com.sawtai.agent.agent

import com.sawtai.agent.model.AgentAction
import com.sawtai.agent.model.RiskLevel

data class PolicyDecision(
    val allowedActions: List<AgentAction>,
    val rejectedTools: List<String>,
    val highestRisk: RiskLevel,
    val requiresUserConfirmation: Boolean,
    val requiresBiometricPrompt: Boolean
)

/**
 * Authoritative client-side Policy Engine (20 official Play-Store-safe tools).
 * NEVER trusts the backend or LLM risk label blindly.
 */
object PolicyEngine {
    val TOOL_RISK_POLICY: Map<String, RiskLevel> = mapOf(
        "system.set_alarm" to RiskLevel.LOW,
        "system.set_timer" to RiskLevel.LOW,
        "system.toggle_flashlight" to RiskLevel.LOW,
        "system.set_volume" to RiskLevel.LOW,
        "system.set_ringer_mode" to RiskLevel.LOW,
        "system.get_battery" to RiskLevel.LOW,
        "system.get_time" to RiskLevel.LOW,
        "system.open_settings_panel" to RiskLevel.LOW,
        "tts.speak_text" to RiskLevel.LOW,
        "app.open" to RiskLevel.LOW,
        "camera.open" to RiskLevel.LOW,
        "youtube.search" to RiskLevel.LOW,
        "web.search" to RiskLevel.LOW,
        "maps.navigate" to RiskLevel.LOW,
        "share.text" to RiskLevel.LOW,
        "calendar.create_event" to RiskLevel.MEDIUM,
        "phone.dial" to RiskLevel.MEDIUM,
        "phone.call" to RiskLevel.MEDIUM,
        "message.compose_sms" to RiskLevel.MEDIUM,
        "message.compose_whatsapp" to RiskLevel.HIGH,
        "email.compose" to RiskLevel.HIGH
    )

    fun evaluate(
        actions: List<AgentAction>,
        skipConfirmationForCallsAndWhatsApp: Boolean = false
    ): PolicyDecision {
        val allowed = mutableListOf<AgentAction>()
        val rejected = mutableListOf<String>()
        var maxRisk = RiskLevel.LOW

        for (action in actions) {
            val policyRisk = TOOL_RISK_POLICY[action.tool]
            if (policyRisk == null) {
                rejected.add(action.tool)
                continue
            }
            val effectiveRisk = if (action.risk.severity > policyRisk.severity) action.risk else policyRisk
            if (effectiveRisk.severity > maxRisk.severity) {
                maxRisk = effectiveRisk
            }
            allowed.add(action.copy(risk = effectiveRisk))
        }

        val onlyQuickCallsOrChat = allowed.isNotEmpty() && allowed.all {
            it.tool in setOf("phone.call", "phone.dial", "message.compose_whatsapp", "message.compose_sms")
        }
        val needsConfirm = when {
            maxRisk == RiskLevel.LOW -> false
            skipConfirmationForCallsAndWhatsApp && onlyQuickCallsOrChat -> false
            else -> true
        }

        return PolicyDecision(
            allowedActions = allowed,
            rejectedTools = rejected,
            highestRisk = maxRisk,
            requiresUserConfirmation = needsConfirm,
            requiresBiometricPrompt = needsConfirm && maxRisk == RiskLevel.HIGH
        )
    }
}
