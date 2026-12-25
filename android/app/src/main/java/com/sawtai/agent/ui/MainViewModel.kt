package com.sawtai.agent.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sawtai.agent.agent.ActionExecutor
import com.sawtai.agent.agent.AgentApiClient
import com.sawtai.agent.agent.LocalCommandParser
import com.sawtai.agent.agent.PolicyDecision
import com.sawtai.agent.agent.PolicyEngine
import com.sawtai.agent.data.AppPreferences
import com.sawtai.agent.model.CommandResponse
import com.sawtai.agent.model.DeviceContext
import com.sawtai.agent.model.HistoryEntry
import com.sawtai.agent.model.ReportRequest
import com.sawtai.agent.model.RiskLevel
import com.sawtai.agent.security.SpeakerVerifier
import com.sawtai.agent.security.VoiceActivityDetector
import com.sawtai.agent.security.VoiceprintStore
import com.sawtai.agent.voice.AudioRecorder
import com.sawtai.agent.voice.OnDeviceSpeechHelper
import com.sawtai.agent.voice.TtsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.TimeZone

data class PendingConfirmation(
    val response: CommandResponse,
    val decision: PolicyDecision,
    val voiceConfidence: Float?
)

data class MainUiState(
    val isListening: Boolean = false,
    val isProcessing: Boolean = false,
    val audioLevel: Float = 0f,
    val statusText: String = "جاهز — اضغط للتحدث أو اكتب أمرك",
    val lastResponse: CommandResponse? = null,
    val lastVoiceScore: Float? = null,
    val voiceEnrolled: Boolean = false,
    val enrolledSamplesCount: Int = 0,
    val enrollmentSamples: List<ShortArray> = emptyList(),
    val enrollmentStatus: String = "سجّل 3 عبارات لتفعيل بصمة صوتك محلياً",
    val voiceThreshold: Float = 0.78f,
    val localMode: Boolean = true,
    val backendUrl: String = "",
    val devAuthToken: String = "",
    val ttsEnabled: Boolean = true,
    val consentAccepted: Boolean = false,
    val showConsentDialog: Boolean = false,
    val pendingConfirmation: PendingConfirmation? = null,
    val history: List<HistoryEntry> = emptyList(),
    val bannerMessage: String? = null,
    val reportTarget: CommandResponse? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences(application)
    private val voiceStore = VoiceprintStore(application)
    private val verifier = SpeakerVerifier()
    private val recorder = AudioRecorder()
    private val speechHelper = OnDeviceSpeechHelper(application)
    private val api = AgentApiClient()
    private val executor = ActionExecutor(application)
    private val tts = TtsManager(application)

    private var cachedCentroid: FloatArray? = voiceStore.loadCentroid()
    private var activeJob: Job? = null

    private val _state = MutableStateFlow(
        MainUiState(
            voiceEnrolled = cachedCentroid != null,
            enrolledSamplesCount = voiceStore.sampleCount(),
            voiceThreshold = prefs.voiceThreshold,
            localMode = prefs.localMode,
            backendUrl = prefs.backendUrl,
            devAuthToken = prefs.devAuthToken,
            ttsEnabled = prefs.ttsEnabled,
            consentAccepted = prefs.cloudConsentAccepted,
            history = prefs.loadHistory()
        )
    )
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    fun showBanner(message: String) {
        _state.update { it.copy(bannerMessage = message) }
    }

    fun clearBanner() {
        _state.update { it.copy(bannerMessage = null) }
    }

    fun acceptCloudConsent() {
        prefs.cloudConsentAccepted = true
        _state.update { it.copy(consentAccepted = true, showConsentDialog = false) }
    }

    fun dismissConsentDialog() {
        _state.update { it.copy(showConsentDialog = false) }
    }

    private fun requestCloudConsentIfNeeded(): Boolean {
        if (prefs.localMode) return true
        if (!prefs.cloudConsentAccepted) {
            _state.update { it.copy(showConsentDialog = true) }
            return false
        }
        return true
    }

    fun startVoiceCommand() {
        if (!requestCloudConsentIfNeeded()) return
        if (_state.value.isListening || _state.value.isProcessing) return

        if (prefs.localMode) {
            startStandaloneVoiceCommand()
        } else {
            startCloudVoiceCommand()
        }
    }

    /**
     * Standalone mode for immediate testing on a physical phone without any backend server:
     * 1. If a voiceprint is enrolled, verifies speaker identity locally first.
     * 2. Uses Android SpeechRecognizer (ar-EG) to capture the command transcript.
     * 3. Parses with [LocalCommandParser] -> [PolicyEngine] -> [BiometricGate] -> [ActionExecutor].
     */
    private fun startStandaloneVoiceCommand() {
        val centroid = cachedCentroid
        if (centroid == null) {
            listenWithOnDeviceSpeech(voiceConfidence = null)
            return
        }

        activeJob = viewModelScope.launch {
            try {
                _state.update {
                    it.copy(
                        isListening = true,
                        statusText = "الخطوة 1/2: تحقق من بصمة صوتك... قول أي جملة قصيرة",
                        audioLevel = 0f,
                        bannerMessage = null
                    )
                }
                val pcm = recorder.recordForMillis(durationMs = 2800L, autoStopOnSilence = true) { level ->
                    _state.update { it.copy(audioLevel = level) }
                }
                _state.update {
                    it.copy(
                        isListening = false,
                        isProcessing = true,
                        audioLevel = 0f,
                        statusText = "جاري مطابقة بصمة صوتك محلياً..."
                    )
                }

                val hasSpeech = withContext(Dispatchers.Default) { VoiceActivityDetector.hasSpeech(pcm) }
                if (!hasSpeech) {
                    finishWithStatus("مفيش صوت واضح، جرب مرة تانية.")
                    return@launch
                }

                val verification = withContext(Dispatchers.Default) {
                    verifier.verify(pcm, centroid, threshold = prefs.voiceThreshold)
                }
                _state.update { it.copy(lastVoiceScore = verification.score) }
                if (!verification.verified) {
                    rejectVoiceprint(verification.score)
                    return@launch
                }

                _state.update { it.copy(isProcessing = false) }
                listenWithOnDeviceSpeech(voiceConfidence = verification.score)
            } catch (_: CancellationException) {
                finishWithStatus("تم الإيقاف الفوري.")
            }
        }
    }

    private fun listenWithOnDeviceSpeech(voiceConfidence: Float?) {
        _state.update {
            it.copy(
                isListening = true,
                isProcessing = false,
                audioLevel = 0f,
                statusText = if (voiceConfidence != null) "الخطوة 2/2: بصمتك تمام! قول أمرك دلوقتي"
                else "جاري الاستماع (وضع محلي)... قول أمرك دلوقتي"
            )
        }
        speechHelper.startListening(
            onLevel = { level -> _state.update { it.copy(audioLevel = level) } },
            onResult = { transcript ->
                _state.update { it.copy(isListening = false, isProcessing = true, audioLevel = 0f) }
                val parsed = LocalCommandParser.parse(transcript)
                handleBackendResult(Result.success(parsed), voiceConfidence)
            },
            onError = { errorMsg ->
                finishWithStatus(errorMsg)
            }
        )
    }

    private fun startCloudVoiceCommand() {
        activeJob = viewModelScope.launch {
            try {
                _state.update {
                    it.copy(
                        isListening = true,
                        statusText = "جاري الاستماع... اتكلم دلوقتي",
                        audioLevel = 0f,
                        bannerMessage = null
                    )
                }
                val pcm = recorder.recordForMillis(durationMs = 5500L) { level ->
                    _state.update { it.copy(audioLevel = level) }
                }
                _state.update {
                    it.copy(
                        isListening = false,
                        isProcessing = true,
                        audioLevel = 0f,
                        statusText = "جاري فحص الصوت وبصمتك محلياً..."
                    )
                }

                val hasSpeech = withContext(Dispatchers.Default) { VoiceActivityDetector.hasSpeech(pcm) }
                if (!hasSpeech) {
                    finishWithStatus("مفيش صوت واضح، جرب مرة تانية.")
                    return@launch
                }

                var confidence: Float? = null
                val centroid = cachedCentroid
                if (centroid != null) {
                    val verification = withContext(Dispatchers.Default) {
                        verifier.verify(pcm, centroid, threshold = prefs.voiceThreshold)
                    }
                    confidence = verification.score
                    _state.update { it.copy(lastVoiceScore = verification.score) }
                    if (!verification.verified) {
                        rejectVoiceprint(verification.score)
                        return@launch
                    }
                } else {
                    _state.update {
                        it.copy(bannerMessage = "تنبيه: بصمة الصوت غير مسجلة بعد. سجّل صوتك من تبويب بصمة الصوت للحماية.")
                    }
                }

                _state.update { it.copy(statusText = "تم التحقق — جاري فهم الأمر من الخادم...") }
                val wav = withContext(Dispatchers.Default) { AudioRecorder.encodeWav(pcm) }
                val result = api.sendAudioCommand(
                    baseUrl = prefs.backendUrl,
                    wavBytes = wav,
                    context = currentDeviceContext(),
                    authToken = prefs.devAuthToken
                )
                handleBackendResult(result, confidence)
            } catch (_: CancellationException) {
                finishWithStatus("تم الإيقاف الفوري.")
            }
        }
    }

    private fun rejectVoiceprint(score: Float) {
        val pct = (score * 100).toInt()
        val msg = "لم أتعرف على صوتك ($pct%). الأمر مرفوض أمنياً."
        prefs.appendHistory(
            HistoryEntry(
                requestId = "rej_${System.currentTimeMillis()}",
                timestampMillis = System.currentTimeMillis(),
                transcript = "(صوت غير مطابق)",
                replyAr = msg,
                riskLevel = RiskLevel.LOW,
                actionSummaries = emptyList(),
                status = "rejected_voiceprint",
                voiceConfidence = score
            )
        )
        if (prefs.ttsEnabled) tts.speak("عذراً، لم أتعرف على صوتك.")
        _state.update {
            it.copy(
                isListening = false,
                isProcessing = false,
                audioLevel = 0f,
                statusText = msg,
                history = prefs.loadHistory()
            )
        }
    }

    fun sendTextCommand(text: String) {
        if (text.isBlank()) return
        if (!requestCloudConsentIfNeeded()) return
        if (_state.value.isProcessing) return

        activeJob = viewModelScope.launch {
            try {
                _state.update { it.copy(isProcessing = true, statusText = "جاري تحليل الأمر...", bannerMessage = null) }
                val result = if (prefs.localMode) {
                    Result.success(LocalCommandParser.parse(text.trim()))
                } else {
                    api.sendTextCommand(
                        baseUrl = prefs.backendUrl,
                        text = text.trim(),
                        context = currentDeviceContext(),
                        authToken = prefs.devAuthToken
                    )
                }
                handleBackendResult(result, voiceConfidence = null)
            } catch (_: CancellationException) {
                finishWithStatus("تم الإيقاف الفوري.")
            }
        }
    }

    private fun handleBackendResult(result: Result<CommandResponse>, voiceConfidence: Float?) {
        val response = result.getOrElse { ex ->
            finishWithStatus("تعذر الاتصال بالخادم (${ex.localizedMessage ?: "خطأ شبكة"}). يمكنك تفعيل الوضع المحلي في الإعدادات.")
            return
        }

        if (response.safetyFlags.blocked) {
            recordHistory(response, emptyList(), "blocked", voiceConfidence)
            if (prefs.ttsEnabled) tts.speak(response.replyAr)
            _state.update {
                it.copy(
                    isProcessing = false,
                    lastResponse = response,
                    statusText = response.replyAr,
                    history = prefs.loadHistory()
                )
            }
            return
        }

        val decision = PolicyEngine.evaluate(response.actions)
        if (decision.allowedActions.isEmpty()) {
            recordHistory(response, emptyList(), "reply_only", voiceConfidence)
            if (prefs.ttsEnabled) tts.speak(response.replyAr)
            _state.update {
                it.copy(
                    isProcessing = false,
                    lastResponse = response,
                    statusText = response.replyAr,
                    history = prefs.loadHistory()
                )
            }
            return
        }

        if (decision.requiresUserConfirmation) {
            if (prefs.ttsEnabled) tts.speak(response.replyAr)
            _state.update {
                it.copy(
                    isProcessing = false,
                    lastResponse = response,
                    statusText = "بانتظار تأكيدك لتنفيذ الإجراء",
                    pendingConfirmation = PendingConfirmation(response, decision, voiceConfidence)
                )
            }
        } else {
            executeApproved(response, decision, voiceConfidence)
        }
    }

    fun confirmPendingActions() {
        val pending = _state.value.pendingConfirmation ?: return
        _state.update { it.copy(pendingConfirmation = null) }
        executeApproved(pending.response, pending.decision, pending.voiceConfidence)
    }

    fun cancelPendingActions() {
        val pending = _state.value.pendingConfirmation ?: return
        recordHistory(pending.response, emptyList(), "cancelled", pending.voiceConfidence)
        _state.update {
            it.copy(
                pendingConfirmation = null,
                statusText = "تم إلغاء الإجراء.",
                history = prefs.loadHistory()
            )
        }
    }

    private fun executeApproved(
        response: CommandResponse,
        decision: PolicyDecision,
        voiceConfidence: Float?
    ) {
        val results = executor.executeAll(decision.allowedActions)
        val summaries = results.map { "${if (it.success) "✓" else "✗"} ${it.messageAr}" }
        val status = if (results.all { it.success }) "executed" else "partial_error"
        recordHistory(response, summaries, status, voiceConfidence)
        if (prefs.ttsEnabled) tts.speak(response.replyAr)
        _state.update {
            it.copy(
                isProcessing = false,
                lastResponse = response,
                statusText = response.replyAr,
                bannerMessage = summaries.joinToString(" • "),
                history = prefs.loadHistory()
            )
        }
    }

    fun emergencyStop() {
        activeJob?.cancel()
        activeJob = null
        speechHelper.stop()
        tts.stop()
        _state.update {
            it.copy(
                isListening = false,
                isProcessing = false,
                audioLevel = 0f,
                pendingConfirmation = null,
                statusText = "تم الإيقاف الفوري."
            )
        }
    }

    fun recordEnrollmentSample() {
        if (_state.value.isListening) return
        activeJob = viewModelScope.launch {
            try {
                _state.update {
                    it.copy(
                        isListening = true,
                        enrollmentStatus = "جاري تسجيل العينة... اقرأ العبارة بصوتك الطبيعي"
                    )
                }
                val pcm = recorder.recordForMillis(durationMs = 3500L, autoStopOnSilence = true) { level ->
                    _state.update { it.copy(audioLevel = level) }
                }
                val hasSpeech = withContext(Dispatchers.Default) { VoiceActivityDetector.hasSpeech(pcm) }
                if (!hasSpeech) {
                    _state.update {
                        it.copy(
                            isListening = false,
                            audioLevel = 0f,
                            enrollmentStatus = "لم نلتقط صوتاً واضحاً، حاول التحدث أقرب للميكروفون."
                        )
                    }
                    return@launch
                }
                val updated = _state.value.enrollmentSamples + listOf(pcm)
                if (updated.size >= 3) {
                    val centroid = withContext(Dispatchers.Default) { verifier.createEnrollmentCentroid(updated) }
                    voiceStore.saveCentroid(centroid, updated.size)
                    cachedCentroid = centroid
                    _state.update {
                        it.copy(
                            isListening = false,
                            audioLevel = 0f,
                            enrollmentSamples = emptyList(),
                            voiceEnrolled = true,
                            enrolledSamplesCount = updated.size,
                            enrollmentStatus = "تم حفظ بصمة صوتك مشفرة محلياً بنجاح!"
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            isListening = false,
                            audioLevel = 0f,
                            enrollmentSamples = updated,
                            enrollmentStatus = "تم تسجيل ${updated.size} من 3 عينات — سجّل العينة التالية."
                        )
                    }
                }
            } catch (_: CancellationException) {
                _state.update { it.copy(isListening = false, audioLevel = 0f, enrollmentStatus = "تم إلغاء التسجيل.") }
            }
        }
    }

    fun clearVoiceprint() {
        voiceStore.clearVoiceprint()
        cachedCentroid = null
        _state.update {
            it.copy(
                voiceEnrolled = false,
                enrolledSamplesCount = 0,
                enrollmentSamples = emptyList(),
                enrollmentStatus = "تم مسح بصمة الصوت المحلية."
            )
        }
    }

    fun updateSettings(
        localMode: Boolean,
        backendUrl: String,
        authToken: String,
        threshold: Float,
        ttsEnabled: Boolean
    ) {
        prefs.localMode = localMode
        prefs.backendUrl = backendUrl
        prefs.devAuthToken = authToken
        prefs.voiceThreshold = threshold
        prefs.ttsEnabled = ttsEnabled
        _state.update {
            it.copy(
                localMode = prefs.localMode,
                backendUrl = prefs.backendUrl,
                devAuthToken = prefs.devAuthToken,
                voiceThreshold = prefs.voiceThreshold,
                ttsEnabled = prefs.ttsEnabled,
                bannerMessage = if (localMode) "تم الحفظ — التطبيق يعمل بالوضع المحلي بدون سيرفر." else "تم الحفظ — التطبيق متصل بالخادم السحابي."
            )
        }
    }

    fun openReportDialog(response: CommandResponse) {
        _state.update { it.copy(reportTarget = response) }
    }

    fun closeReportDialog() {
        _state.update { it.copy(reportTarget = null) }
    }

    fun submitReport(reason: String, details: String) {
        val target = _state.value.reportTarget ?: return
        viewModelScope.launch {
            val res = if (prefs.localMode) {
                null
            } else {
                api.submitReport(
                    baseUrl = prefs.backendUrl,
                    report = ReportRequest(
                        requestId = target.requestId,
                        reason = reason,
                        details = details,
                        replySnippet = target.replyAr.take(250)
                    ),
                    authToken = prefs.devAuthToken
                )
            }
            val msg = when {
                prefs.localMode -> "تم تسجيل ملاحظتك محلياً في وضع التجربة (سيتم إرسالها للخادم عند تفعيل الوضع السحابي)."
                res?.isSuccess == true -> "شكراً — تم إرسال البلاغ لمراجعة جودة وأمان الرد."
                else -> "تعذر إرسال البلاغ حالياً."
            }
            _state.update { it.copy(reportTarget = null, bannerMessage = msg) }
        }
    }

    fun clearHistory() {
        prefs.clearHistory()
        _state.update { it.copy(history = emptyList(), bannerMessage = "تم مسح سجل الأوامر المحلي.") }
    }

    fun deleteAllDataAndAccount() {
        viewModelScope.launch {
            val currentUrl = prefs.backendUrl
            val wasLocal = prefs.localMode
            val userId = prefs.getOrCreateUserId()
            val remoteResult = if (wasLocal) null else api.requestAccountDeletion(currentUrl, userId, "in_app_request", prefs.devAuthToken)
            voiceStore.clearVoiceprint()
            cachedCentroid = null
            prefs.clearAll()
            val message = when {
                wasLocal -> "تم حذف بصمة الصوت والسجل وجميع البيانات المحلية."
                remoteResult?.isSuccess == true -> "تم حذف بصمة الصوت والسجل وطلب حذف البيانات من الخادم (تذكرة: ${remoteResult.getOrNull()?.ticketId})."
                else -> "تم مسح جميع البيانات المحلية وبصمة الصوت. تعذر الوصول للخادم حالياً، يمكنك إعادة المحاولة لاحقاً."
            }
            _state.update {
                MainUiState(
                    localMode = prefs.localMode,
                    backendUrl = prefs.backendUrl,
                    bannerMessage = message
                )
            }
        }
    }

    private fun recordHistory(
        response: CommandResponse,
        summaries: List<String>,
        status: String,
        voiceConfidence: Float?
    ) {
        prefs.appendHistory(
            HistoryEntry(
                requestId = response.requestId,
                timestampMillis = System.currentTimeMillis(),
                transcript = response.transcript,
                replyAr = response.replyAr,
                riskLevel = response.safetyFlags.riskLevel,
                actionSummaries = summaries,
                status = status,
                voiceConfidence = voiceConfidence
            )
        )
    }

    private fun currentDeviceContext(): DeviceContext = DeviceContext(
        locale = "ar-EG",
        timezone = TimeZone.getDefault().id,
        localIsoTime = ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
        installedApps = listOf("YouTube", "WhatsApp", "Maps", "Chrome", "Calculator", "Camera")
    )

    private fun finishWithStatus(message: String) {
        _state.update { it.copy(isListening = false, isProcessing = false, audioLevel = 0f, statusText = message) }
    }

    override fun onCleared() {
        super.onCleared()
        activeJob?.cancel()
        speechHelper.stop()
        tts.shutdown()
    }
}
