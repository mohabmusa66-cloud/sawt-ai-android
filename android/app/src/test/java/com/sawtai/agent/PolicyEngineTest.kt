package com.sawtai.agent

import com.sawtai.agent.agent.PolicyEngine
import com.sawtai.agent.model.AgentAction
import com.sawtai.agent.model.RiskLevel
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyEngineTest {

    @Test
    fun rejectsDisallowedToolsAndPreventsRiskDowngrade() {
        val actions = listOf(
            AgentAction(tool = "accessibility.tap", params = JsonObject(emptyMap()), risk = RiskLevel.LOW),
            AgentAction(tool = "email.compose", params = JsonObject(emptyMap()), risk = RiskLevel.LOW)
        )
        val decision = PolicyEngine.evaluate(actions)

        assertEquals(listOf("accessibility.tap"), decision.rejectedTools)
        assertEquals(1, decision.allowedActions.size)
        assertEquals(RiskLevel.HIGH, decision.highestRisk)
        assertTrue(decision.requiresUserConfirmation)
        assertTrue(decision.requiresBiometricPrompt)
    }

    @Test
    fun lowRiskActionsExecuteDirectly() {
        val actions = listOf(
            AgentAction(tool = "system.set_alarm", risk = RiskLevel.LOW),
            AgentAction(tool = "system.toggle_flashlight", risk = RiskLevel.LOW)
        )
        val decision = PolicyEngine.evaluate(actions)

        assertTrue(decision.rejectedTools.isEmpty())
        assertEquals(RiskLevel.LOW, decision.highestRisk)
        assertFalse(decision.requiresUserConfirmation)
        assertFalse(decision.requiresBiometricPrompt)
    }
}
