package com.sawtai.agent.voice

import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import com.sawtai.agent.MainActivity

class SawtVoiceSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return SawtVoiceSession(this)
    }

    private class SawtVoiceSession(
        private val service: SawtVoiceSessionService
    ) : VoiceInteractionSession(service) {
        override fun onShow(args: Bundle?, showFlags: Int) {
            super.onShow(args, showFlags)
            val intent = Intent(service, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_START_LISTENING, true)
            }
            service.startActivity(intent)
            hide()
        }
    }

    companion object {
        const val EXTRA_START_LISTENING = "com.sawtai.agent.START_LISTENING"
    }
}
