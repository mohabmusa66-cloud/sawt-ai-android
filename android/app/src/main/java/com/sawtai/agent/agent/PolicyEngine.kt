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
 * Authoritative client-side Policy Engine.
 * NEVER trusts the backend or LLM risk label blindly: enforces an explicit local allowlist
 * and forces biometric confirmation for HIGH-risk actions.
 */
object PolicyEngine {
    val TOOL_RISK_POLICY: Map<String, RiskLevel> = mapOf(
        "system.set_alarm" to RiskLevel.LOW,
        "system.set_timer" to RiskLevel.LOW,
        "system.toggle_flashlight" to RiskLevel.LOW,
        "system.set_volume" to RiskLevel.LOW,
        "system.open_settings_panel" to RiskLevel.LOW,
        "app.open" to RiskLevel.LOW,
        "web.search" to RiskLevel.LOW,
        "maps.navigate" to RiskLevel.LOW,
        "calendar.create_event" to RiskLevel.MEDIUM,
        "phone.dial" to RiskLevel.MEDIUM,
        "message.compose_whatsapp" to RiskLevel.HIGH,
        "email.compose" to RiskLevel.HIGH
    )

    fun evaluate(actions: List<AgentAction>): PolicyDecision {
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

        return PolicyDecision(
            allowedActions = allowed,
            rejectedTools = rejected,
            highestRisk = maxRisk,
            requiresUserConfirmation = maxRisk != RiskLevel.LOW,
            requiresBiometricPrompt = maxRisk == RiskLevel.HIGH
        )
    }
}
