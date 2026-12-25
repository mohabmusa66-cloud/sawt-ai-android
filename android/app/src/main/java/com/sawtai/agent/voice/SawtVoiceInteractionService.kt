package com.sawtai.agent.voice

import android.service.voice.VoiceInteractionService

/**
 * Registers Sawt AI as an eligible default Digital Assistant (RoleManager.ROLE_ASSISTANT).
 * Triggered via official OS assistant gestures instead of prohibited AccessibilityService hooks.
 */
class SawtVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
    }
}
