package com.sawtai.agent.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sawtai.agent.agent.ActionExecutor
import com.sawtai.agent.agent.AgentApiClient
import com.sawtai.agent.agent.FreeAiClient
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
import com.sawtai.agent.voice.LaylaWakeService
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
    val statusText: String = "أهلاً بيك! أنا ليلي — دوس ع المايك أو ناديني «يا ليلي»",
    val lastResponse: CommandResponse? = null,
    val lastVoiceScore: Float? = null,
    val voiceEnrolled: Boolean = false,
    val enrolledSamplesCount: Int = 0,
    val enrollmentSamples: List<ShortArray> = emptyList(),
    val enrollmentStatus: String = "سجّل ٣ جمل عشان أعرف صوتك ومسمعش غيرك",
    val voiceThreshold: Float = 0.78f,
    val localMode: Boolean = true,
    val freeAiEnabled: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val skipConfirmCallsAndWa: Boolean = false,
    val hasMicPermission: Boolean = false,
    val hasContactsPermission: Boolean = false,
    val hasCallPermission: Boolean = false,
    val hasNotifPermission: Boolean = false,
    val hasDndPermission: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val ignoresBatteryOptimization: Boolean = false,
    val egyptianTtsReady: Boolean = false,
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
    private val appContext = application.applicationContext
    private val prefs = AppPreferences(application)
    private val voiceStore = VoiceprintStore(application)
    private val verifier = SpeakerVerifier()
    private val recorder = AudioRecorder()
    private val speechHelper = OnDeviceSpeechHelper(application)
    private val api = AgentApiClient()
    private val freeAi = FreeAiClient()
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
            freeAiEnabled = prefs.freeAiEnabled,
            wakeWordEnabled = prefs.wakeWordEnabled && LaylaWakeService.isRunning,
            skipConfirmCallsAndWa = prefs.skipConfirmCallsAndWa,
            backendUrl = prefs.backendUrl,
            devAuthToken = prefs.devAuthToken,
            ttsEnabled = prefs.ttsEnabled,
            consentAccepted = prefs.cloudConsentAccepted,
            history = prefs.loadHistory()
        )
    )
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    init {
        refreshPermissions()
    }

    fun refreshPermissions() {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isGranted(Manifest.permission.POST_NOTIFICATIONS)
        } else true
        _state.update {
            it.copy(
                hasMicPermission = isGranted(Manifest.permission.RECORD_AUDIO),
                hasContactsPermission = isGranted(Manifest.permission.READ_CONTACTS),
                hasCallPermission = isGranted(Manifest.permission.CALL_PHONE),
                hasNotifPermission = hasNotif,
                hasDndPermission = nm?.isNotificationPolicyAccessGranted == true,
                hasOverlayPermission = Settings.canDrawOverlays(appContext),
                ignoresBatteryOptimization = pm?.isIgnoringBatteryOptimizations(appContext.packageName) == true,
                egyptianTtsReady = tts.isEgyptianVoiceActive(),
                wakeWordEnabled = LaylaWakeService.isRunning
            )
        }
    }

    private fun isGranted(perm: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, perm) == PackageManager.PERMISSION_GRANTED

    fun showBanner(message: String) {
        _state.update { it.copy(bannerMessage = message) }
    }

    fun clearBanner() {
        _state.update { it.copy(bannerMessage = null) }
    }

    fun testLaylaVoice() {
        tts.testVoice()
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

    fun toggleWakeWordService(enabled: Boolean) {
        if (enabled) {
            if (!isGranted(Manifest.permission.RECORD_AUDIO)) {
                showBanner("لازم توافق على صلاحية المايكروفون الأول عشان ليلي تسمعك في الخلفية.")
                return
            }
            prefs.wakeWordEnabled = true
            runCatching { LaylaWakeService.start(appContext) }
                .onSuccess {
                    _state.update { it.copy(wakeWordEnabled = true) }
                    showBanner("تمام! ليلي شغّالة في الخلفية دلوقتي — قول «يا ليلي» في أي وقت.")
                }
                .onFailure {
                    prefs.wakeWordEnabled = false
                    _state.update { it.copy(wakeWordEnabled = false) }
                    showBanner("معرفتش أشغّل خدمة الخلفية، جرب تاني بعد ما تفعّل صلاحية الإشعارات.")
                }
        } else {
            prefs.wakeWordEnabled = false
            runCatching { LaylaWakeService.stop(appContext) }
            _state.update { it.copy(wakeWordEnabled = false) }
            showBanner("تمام، وقفت الاستماع في الخلفية.")
        }
    }

    fun startVoiceCommand() {
        if (!requestCloudConsentIfNeeded()) return
        if (_state.value.isListening || _state.value.isProcessing) return

        LaylaWakeService.pausedForActiveSession = true
        if (prefs.localMode) {
            startStandaloneVoiceCommand()
        } else {
            startCloudVoiceCommand()
        }
    }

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
                        statusText = "الخطوة ١/٢: قولي كلمة قصيرة أتأكد إنه صوتك",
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
                        statusText = "ثواني بتأكد من بصمة صوتك..."
                    )
                }

                val hasSpeech = withContext(Dispatchers.Default) { VoiceActivityDetector.hasSpeech(pcm) }
                if (!hasSpeech) {
                    finishWithStatus("مسمعتش صوت واضح، جرب تاني.")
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
                finishWithStatus("وقفت فوراً.")
            }
        }
    }

    private fun listenWithOnDeviceSpeech(voiceConfidence: Float?) {
        _state.update {
            it.copy(
                isListening = true,
                isProcessing = false,
                audioLevel = 0f,
                statusText = if (voiceConfidence != null) "تمام ده صوتك! قولي عايز إيه يا فندم"
                else "سامعاك، قولي أعملك إيه دلوقتي..."
            )
        }
        speechHelper.startListening(
            onLevel = { level -> _state.update { it.copy(audioLevel = level) } },
            onResult = { transcript ->
                _state.update { it.copy(isListening = false, isProcessing = true, audioLevel = 0f) }
                processLocalOrFreeAi(transcript, voiceConfidence)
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
                        statusText = "سامعاك، اتكلم براحتك...",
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
                        statusText = "ثواني بتأكد من صوتك..."
                    )
                }

                val hasSpeech = withContext(Dispatchers.Default) { VoiceActivityDetector.hasSpeech(pcm) }
                if (!hasSpeech) {
                    finishWithStatus("مسمعتش صوت واضح، جرب تاني.")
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
                        it.copy(bannerMessage = "خد بالك: انت لسه مسجلتش بصمة صوتك، سجلها من تبويب «بصمتك» عشان الحماية.")
                    }
                }

                _state.update { it.copy(statusText = "تمام، بفهم أمرك دلوقتي...") }
                val wav = withContext(Dispatchers.Default) { AudioRecorder.encodeWav(pcm) }
                val result = api.sendAudioCommand(
                    baseUrl = prefs.backendUrl,
                    wavBytes = wav,
                    context = currentDeviceContext(),
                    authToken = prefs.devAuthToken
                )
                handleBackendResult(result, confidence)
            } catch (_: CancellationException) {
                finishWithStatus("وقفت فوراً.")
            }
        }
    }

    private fun rejectVoiceprint(score: Float) {
        val pct = (score * 100).toInt()
        val msg = "مش عارفة الصوت ده ($pct%). مش هنفّذ الأمر غير لصاحب الموبايل."
        prefs.appendHistory(
            HistoryEntry(
                requestId = "rej_${System.currentTimeMillis()}",
                timestampMillis = System.currentTimeMillis(),
                transcript = "(صوت مختلف)",
                replyAr = msg,
                riskLevel = RiskLevel.LOW,
                actionSummaries = emptyList(),
                status = "rejected_voiceprint",
                voiceConfidence = score
            )
        )
        if (prefs.ttsEnabled) tts.speak("آسفة، ده مش صوت صاحب الموبايل.")
        LaylaWakeService.pausedForActiveSession = false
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

        if (prefs.localMode) {
            processLocalOrFreeAi(text.trim(), voiceConfidence = null)
        } else {
            activeJob = viewModelScope.launch {
                try {
                    _state.update { it.copy(isProcessing = true, statusText = "ثواني بفهم طلبك...", bannerMessage = null) }
                    val result = api.sendTextCommand(
                        baseUrl = prefs.backendUrl,
                        text = text.trim(),
                        context = currentDeviceContext(),
                        authToken = prefs.devAuthToken
                    )
                    handleBackendResult(result, voiceConfidence = null)
                } catch (_: CancellationException) {
                    finishWithStatus("وقفت فوراً.")
                }
            }
        }
    }

    private fun processLocalOrFreeAi(text: String, voiceConfidence: Float?) {
        activeJob = viewModelScope.launch {
            try {
                _state.update { it.copy(isProcessing = true, statusText = "ثواني بفكرلك...", bannerMessage = null) }
                val parsed = LocalCommandParser.parse(text)
                val isUnmatchedFallback = parsed.actions.isEmpty() &&
                    !parsed.safetyFlags.blocked &&
                    parsed.replyAr.startsWith("مش فاهماك أوي")

                if (isUnmatchedFallback && prefs.freeAiEnabled) {
                    _state.update { it.copy(statusText = "بسأللك السيرفر المجاني دلوقتي...") }
                    val aiReply = freeAi.askEgyptianChat(parsed.transcript)
                    if (aiReply.isSuccess) {
                        val enriched = parsed.copy(
                            provider = "free-ai-pollinations",
                            replyAr = aiReply.getOrThrow()
                        )
                        handleBackendResult(Result.success(enriched), voiceConfidence)
                        return@launch
                    }
                }
                handleBackendResult(Result.success(parsed), voiceConfidence)
            } catch (_: CancellationException) {
                finishWithStatus("وقفت فوراً.")
            }
        }
    }

    private fun handleBackendResult(result: Result<CommandResponse>, voiceConfidence: Float?) {
        val response = result.getOrElse { ex ->
            finishWithStatus("مش عارفة أوصل للسيرفر (${ex.localizedMessage ?: "مشكلة نت"}). شغّل الوضع المحلي من الإعدادات.")
            return
        }

        if (response.safetyFlags.blocked) {
            recordHistory(response, emptyList(), "blocked", voiceConfidence)
            if (prefs.ttsEnabled) tts.speak(response.replyAr) else LaylaWakeService.pausedForActiveSession = false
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

        val decision = PolicyEngine.evaluate(
            actions = response.actions,
            skipConfirmationForCallsAndWhatsApp = prefs.skipConfirmCallsAndWa
        )
        if (decision.allowedActions.isEmpty()) {
            recordHistory(response, emptyList(), "reply_only", voiceConfidence)
            if (prefs.ttsEnabled) tts.speak(response.replyAr) else LaylaWakeService.pausedForActiveSession = false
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
            if (prefs.ttsEnabled) tts.speak("${response.replyAr} أكدلي بس عشان أنفذ.") else LaylaWakeService.pausedForActiveSession = false
            _state.update {
                it.copy(
                    isProcessing = false,
                    lastResponse = response,
                    statusText = "مستنية تأكيدك عشان أنفذ",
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
        LaylaWakeService.pausedForActiveSession = false
        _state.update {
            it.copy(
                pendingConfirmation = null,
                statusText = "تمام، لغيت الأمر.",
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
        val spokenText = results.joinToString("، ") { it.messageAr }.ifBlank { response.replyAr }
        recordHistory(response, summaries, status, voiceConfidence)
        if (prefs.ttsEnabled) tts.speak(spokenText) else LaylaWakeService.pausedForActiveSession = false
        _state.update {
            it.copy(
                isProcessing = false,
                lastResponse = response,
                statusText = spokenText,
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
        LaylaWakeService.pausedForActiveSession = false
        _state.update {
            it.copy(
                isListening = false,
                isProcessing = false,
                audioLevel = 0f,
                pendingConfirmation = null,
                statusText = "وقفت كل حاجة فوراً."
            )
        }
    }

    fun recordEnrollmentSample() {
        if (_state.value.isListening) return
        LaylaWakeService.pausedForActiveSession = true
        activeJob = viewModelScope.launch {
            try {
                _state.update {
                    it.copy(
                        isListening = true,
                        enrollmentStatus = "بسجّل صوتك... اقرأ الجملة بصوتك العادي"
                    )
                }
                val pcm = recorder.recordForMillis(durationMs = 3500L, autoStopOnSilence = true) { level ->
                    _state.update { it.copy(audioLevel = level) }
                }
                val hasSpeech = withContext(Dispatchers.Default) { VoiceActivityDetector.hasSpeech(pcm) }
                if (!hasSpeech) {
                    LaylaWakeService.pausedForActiveSession = false
                    _state.update {
                        it.copy(
                            isListening = false,
                            audioLevel = 0f,
                            enrollmentStatus = "مسمعتش صوت واضح، قرّب شوية من المايك وجرب تاني."
                        )
                    }
                    return@launch
                }
                val updated = _state.value.enrollmentSamples + listOf(pcm)
                if (updated.size >= 3) {
                    val centroid = withContext(Dispatchers.Default) { verifier.createEnrollmentCentroid(updated) }
                    voiceStore.saveCentroid(centroid, updated.size)
                    cachedCentroid = centroid
                    LaylaWakeService.pausedForActiveSession = false
                    _state.update {
                        it.copy(
                            isListening = false,
                            audioLevel = 0f,
                            enrollmentSamples = emptyList(),
                            voiceEnrolled = true,
                            enrolledSamplesCount = updated.size,
                            enrollmentStatus = "تسلم! حفظت بصمة صوتك مشفّرة جوه موبايلك."
                        )
                    }
                } else {
                    LaylaWakeService.pausedForActiveSession = false
                    _state.update {
                        it.copy(
                            isListening = false,
                            audioLevel = 0f,
                            enrollmentSamples = updated,
                            enrollmentStatus = "تمام سجّلت ${updated.size} من ٣ — سجّل اللي بعدها."
                        )
                    }
                }
            } catch (_: CancellationException) {
                LaylaWakeService.pausedForActiveSession = false
                _state.update { it.copy(isListening = false, audioLevel = 0f, enrollmentStatus = "لغيت التسجيل.") }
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
                enrollmentStatus = "مسحت بصمة صوتك من الموبايل."
            )
        }
    }

    fun updateSettings(
        localMode: Boolean,
        freeAiEnabled: Boolean,
        skipConfirmCallsAndWa: Boolean,
        backendUrl: String,
        authToken: String,
        threshold: Float,
        ttsEnabled: Boolean
    ) {
        prefs.localMode = localMode
        prefs.freeAiEnabled = freeAiEnabled
        prefs.skipConfirmCallsAndWa = skipConfirmCallsAndWa
        prefs.backendUrl = backendUrl
        prefs.devAuthToken = authToken
        prefs.voiceThreshold = threshold
        prefs.ttsEnabled = ttsEnabled
        _state.update {
            it.copy(
                localMode = prefs.localMode,
                freeAiEnabled = prefs.freeAiEnabled,
                skipConfirmCallsAndWa = prefs.skipConfirmCallsAndWa,
                backendUrl = prefs.backendUrl,
                devAuthToken = prefs.devAuthToken,
                voiceThreshold = prefs.voiceThreshold,
                ttsEnabled = prefs.ttsEnabled,
                bannerMessage = if (localMode) "حفظت الإعدادات — ليلي شغّالة محلي + الذكاء المجاني." else "حفظت الإعدادات — متوصلة بالسيرفر بتاعك."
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
            val res = if (prefs.localMode) null else api.submitReport(
                baseUrl = prefs.backendUrl,
                report = ReportRequest(
                    requestId = target.requestId,
                    reason = reason,
                    details = details,
                    replySnippet = target.replyAr.take(250)
                ),
                authToken = prefs.devAuthToken
            )
            val msg = when {
                prefs.localMode -> "تمام، سجّلت ملاحظتك عندنا!"
                res?.isSuccess == true -> "شكراً يا فندم، البلاغ وصلنا."
                else -> "معرفتش أبعت البلاغ دلوقتي."
            }
            _state.update { it.copy(reportTarget = null, bannerMessage = msg) }
        }
    }

    fun clearHistory() {
        prefs.clearHistory()
        _state.update { it.copy(history = emptyList(), bannerMessage = "مسحت سجل الأوامر كله.") }
    }

    fun deleteAllDataAndAccount() {
        viewModelScope.launch {
            val currentUrl = prefs.backendUrl
            val wasLocal = prefs.localMode
            val userId = prefs.getOrCreateUserId()
            val remoteResult = if (wasLocal) null else api.requestAccountDeletion(currentUrl, userId, "in_app_request", prefs.devAuthToken)
            runCatching { LaylaWakeService.stop(appContext) }
            voiceStore.clearVoiceprint()
            cachedCentroid = null
            prefs.clearAll()
            val message = when {
                wasLocal -> "مسحت بصمة صوتك والسجل وكل بياناتك من الموبايل."
                remoteResult?.isSuccess == true -> "مسحت كل بياناتك وطلب الحذف اتسجل (تذكرة: ${remoteResult.getOrNull()?.ticketId})."
                else -> "مسحت البيانات المحلية وبصمة الصوت. معرفتش أوصل للسيرفر دلوقتي."
            }
            _state.update {
                MainUiState(
                    localMode = prefs.localMode,
                    freeAiEnabled = prefs.freeAiEnabled,
                    backendUrl = prefs.backendUrl,
                    bannerMessage = message
                )
            }
            refreshPermissions()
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
        installedApps = listOf("YouTube", "WhatsApp", "Telegram", "Facebook", "Instagram", "Maps", "Chrome", "Calculator", "Camera")
    )

    private fun finishWithStatus(message: String) {
        LaylaWakeService.pausedForActiveSession = false
        _state.update { it.copy(isListening = false, isProcessing = false, audioLevel = 0f, statusText = message) }
    }

    override fun onCleared() {
        super.onCleared()
        activeJob?.cancel()
        speechHelper.stop()
        tts.shutdown()
    }
}
