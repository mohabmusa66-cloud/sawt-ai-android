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
import com.sawtai.agent.agent.LaylaLearningHandler
import com.sawtai.agent.agent.LocalCommandParser
import com.sawtai.agent.agent.PolicyDecision
import com.sawtai.agent.agent.PolicyEngine
import com.sawtai.agent.data.AppPreferences
import com.sawtai.agent.data.CustomShortcut
import com.sawtai.agent.data.LaylaMemoryStore
import com.sawtai.agent.data.NetworkMonitor
import com.sawtai.agent.data.ShortcutsStore
import com.sawtai.agent.model.CommandResponse
import com.sawtai.agent.model.DeviceContext
import com.sawtai.agent.model.HistoryEntry
import com.sawtai.agent.model.ReportRequest
import com.sawtai.agent.model.RiskLevel
import com.sawtai.agent.security.SecretStore
import com.sawtai.agent.security.SpeakerVerifier
import com.sawtai.agent.security.VoiceActivityDetector
import com.sawtai.agent.security.VoiceprintProfile
import com.sawtai.agent.security.VoiceprintStore
import com.sawtai.agent.voice.ArabicVoiceOption
import com.sawtai.agent.voice.AudioRecorder
import com.sawtai.agent.voice.LaylaFloatingAvatarService
import com.sawtai.agent.voice.LaylaWakeService
import com.sawtai.agent.voice.OnDeviceSpeechHelper
import com.sawtai.agent.voice.TtsManager
import com.sawtai.agent.voice.VoiceStylePreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

data class ChatBubble(
    val id: String,
    val fromUser: Boolean,
    val text: String
)

data class MainUiState(
    val isListening: Boolean = false,
    val isProcessing: Boolean = false,
    val isSpeaking: Boolean = false,
    val isOnline: Boolean = false,
    val handsFreeEnabled: Boolean = true,
    val handsFreePaused: Boolean = false,
    val floatingAvatarEnabled: Boolean = false,
    val voiceStylePreset: VoiceStylePreset = VoiceStylePreset.NATURAL_GPT,
    val availableArabicVoices: List<ArabicVoiceOption> = emptyList(),
    val selectedVoiceId: String = "",
    val voiceTutEnabled: Boolean = true,
    val voiceTutSpeaker: String = "Hanan",
    val hfTokenSet: Boolean = false,
    val voiceTutUrl: String = "",
    val smartAiKeySet: Boolean = false,
    val smartAiProviderLabel: String = "الوضع التلقائي المجاني",
    val openAiApiKeySet: Boolean = false,
    val openAiVoiceName: String = "nova",
    val currentVoiceLabel: String = "",
    val audioLevel: Float = 0f,
    val statusText: String = "أهلاً بيك! أنا ليلي — سامعاك من غير ما تدوس حاجة",
    val chatMessages: List<ChatBubble> = listOf(
        ChatBubble("welcome", false, "يا أهلاً! أنا ليلي، صاحبتك ومساعدتك. اتكلم علطول، أو قولي «اسمي ...» أو «اتعلمي لما أقول ... اعمل ...».")
    ),
    val shortcuts: List<CustomShortcut> = emptyList(),
    val userName: String = "",
    val learnedFacts: List<String> = emptyList(),
    val lastResponse: CommandResponse? = null,
    val lastVoiceScore: Float? = null,
    val voiceEnrolled: Boolean = false,
    val voiceprintEnabled: Boolean = true,
    val calibratedThreshold: Float? = null,
    val voiceprintNeedsUpgrade: Boolean = false,
    val enrolledSamplesCount: Int = 0,
    val enrollmentSamples: List<ShortArray> = emptyList(),
    val enrollmentStatus: String = "سجّل ٣ جمل عشان أعرف صوتك بدقة ومرفضش صوتك أبداً",
    val voiceTestResult: String? = null,
    val voiceThreshold: Float = 0.72f,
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
    val showReadTextDialog: Boolean = false,
    val pendingConfirmation: PendingConfirmation? = null,
    val history: List<HistoryEntry> = emptyList(),
    val bannerMessage: String? = null,
    val reportTarget: CommandResponse? = null
) {
    val avatarState: LaylaAvatarState
        get() = when {
            isSpeaking -> LaylaAvatarState.SPEAKING
            isProcessing -> LaylaAvatarState.THINKING
            isListening -> LaylaAvatarState.LISTENING
            else -> LaylaAvatarState.IDLE
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val prefs = AppPreferences(application)
    private val secretStore = SecretStore(application)
    private val memoryStore = LaylaMemoryStore(application)
    private val shortcutsStore = ShortcutsStore(application)
    private val voiceStore = VoiceprintStore(application)
    private val verifier = SpeakerVerifier(defaultThreshold = 0.72f)
    private val recorder = AudioRecorder()
    private val speechHelper = OnDeviceSpeechHelper(application)
    private val api = AgentApiClient()
    private val freeAi = FreeAiClient()
    private val executor = ActionExecutor(application)
    private val networkMonitor = NetworkMonitor(application)

    private var tts: TtsManager = TtsManager(
        context = application,
        onSpeakingChanged = { speaking ->
            _state.update { it.copy(isSpeaking = speaking) }
        },
        onSpeechCompleted = {
            scheduleNextHandsFreeListen(delayMs = 500L)
        },
        onReady = {
            refreshArabicVoices()
        }
    )

    private var cachedProfile: VoiceprintProfile? = voiceStore.loadProfile(expectedModelName = verifier.modelName)
    private var activeJob: Job? = null
    private var autoLoopJob: Job? = null
    private var consecutiveTimeouts = 0
    private var appInForeground = true
    private var lastSpokenReply = ""

    private val initialPreset = runCatching {
        VoiceStylePreset.valueOf(prefs.voiceStylePresetName)
    }.getOrDefault(VoiceStylePreset.NATURAL_GPT)

    private val _state = MutableStateFlow(
        MainUiState(
            isOnline = networkMonitor.checkCurrentlyOnline(),
            handsFreeEnabled = prefs.handsFreeEnabled,
            floatingAvatarEnabled = prefs.floatingAvatarEnabled && LaylaFloatingAvatarService.isShowing,
            voiceStylePreset = initialPreset,
            selectedVoiceId = prefs.selectedVoiceId,
            voiceTutEnabled = prefs.voiceTutEnabled,
            voiceTutSpeaker = prefs.voiceTutSpeaker,
            hfTokenSet = secretStore.hfToken.isNotBlank(),
            voiceTutUrl = prefs.voiceTutUrl,
            smartAiKeySet = secretStore.smartAiApiKey.isNotBlank(),
            smartAiProviderLabel = freeAi.detectProvider(secretStore.smartAiApiKey).labelAr,
            openAiApiKeySet = secretStore.openAiApiKey.isNotBlank(),
            openAiVoiceName = prefs.openAiVoiceName,
            shortcuts = shortcutsStore.loadAll(),
            userName = memoryStore.userName,
            learnedFacts = memoryStore.loadFacts(),
            voiceEnrolled = cachedProfile != null,
            voiceprintEnabled = prefs.voiceprintEnabled,
            calibratedThreshold = cachedProfile?.calibratedThreshold,
            voiceprintNeedsUpgrade = voiceStore.needsUpgrade(verifier.modelName),
            enrolledSamplesCount = cachedProfile?.templates?.size ?: 0,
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
        tts.configureVoiceTut(
            enabled = prefs.voiceTutEnabled,
            speaker = prefs.voiceTutSpeaker,
            hfToken = secretStore.hfToken,
            customUrl = prefs.voiceTutUrl
        )
        tts.configureOpenAi(secretStore.openAiApiKey, prefs.openAiVoiceName)
        if (prefs.selectedVoiceId.isNotBlank()) {
            tts.applyVoiceById(prefs.selectedVoiceId)
        }
        tts.applyPreset(initialPreset)
        refreshPermissions()
        refreshArabicVoices()
        viewModelScope.launch {
            var wasOnline = networkMonitor.checkCurrentlyOnline()
            networkMonitor.isOnline.collect { online ->
                _state.update {
                    it.copy(
                        isOnline = online,
                        statusText = if (!online && wasOnline) "مفيش نت دلوقتي — قولي أمر عشان أشتغل أوفلاين" else it.statusText
                    )
                }
                if (!online && wasOnline) {
                    showBanner("مفيش نت دلوقتي — قولي أمر مباشر عشان أشتغل أوفلاين.")
                }
                wasOnline = online
            }
        }
    }

    fun onForegroundChanged(inForeground: Boolean) {
        appInForeground = inForeground
        if (inForeground) {
            refreshPermissions()
            if (prefs.handsFreeEnabled && !_state.value.handsFreePaused && isGranted(Manifest.permission.RECORD_AUDIO)) {
                scheduleNextHandsFreeListen(delayMs = 650L)
            }
        } else {
            autoLoopJob?.cancel()
            if (_state.value.isListening) {
                speechHelper.stop()
                _state.update { it.copy(isListening = false, audioLevel = 0f) }
            }
        }
    }

    private fun scheduleNextHandsFreeListen(delayMs: Long) {
        if (!appInForeground || !prefs.handsFreeEnabled || _state.value.handsFreePaused) return
        if (!isGranted(Manifest.permission.RECORD_AUDIO)) return
        if (_state.value.pendingConfirmation != null || _state.value.showReadTextDialog) return
        if (consecutiveTimeouts >= 3) {
            _state.update {
                it.copy(
                    handsFreePaused = true,
                    statusText = "هدّيت الاستماع عشان البطارية — دوس على ليلي لما تحب نتكلم تاني."
                )
            }
            return
        }
        autoLoopJob?.cancel()
        autoLoopJob = viewModelScope.launch {
            delay(delayMs)
            if (appInForeground &&
                prefs.handsFreeEnabled &&
                !_state.value.handsFreePaused &&
                !_state.value.isListening &&
                !_state.value.isProcessing &&
                !_state.value.isSpeaking &&
                _state.value.pendingConfirmation == null
            ) {
                startVoiceCommand()
            }
        }
    }

    fun onAvatarClicked() {
        if (_state.value.isSpeaking) {
            tts.stop()
            return
        }
        if (_state.value.isListening || _state.value.isProcessing) {
            emergencyStop()
            return
        }
        consecutiveTimeouts = 0
        _state.update { it.copy(handsFreePaused = false) }
        startVoiceCommand()
    }

    fun refreshPermissions() {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isGranted(Manifest.permission.POST_NOTIFICATIONS)
        } else true
        _state.update {
            it.copy(
                isOnline = networkMonitor.checkCurrentlyOnline(),
                hasMicPermission = isGranted(Manifest.permission.RECORD_AUDIO),
                hasContactsPermission = isGranted(Manifest.permission.READ_CONTACTS),
                hasCallPermission = isGranted(Manifest.permission.CALL_PHONE),
                hasNotifPermission = hasNotif,
                hasDndPermission = nm?.isNotificationPolicyAccessGranted == true,
                hasOverlayPermission = Settings.canDrawOverlays(appContext),
                ignoresBatteryOptimization = pm?.isIgnoringBatteryOptimizations(appContext.packageName) == true,
                egyptianTtsReady = tts.isEgyptianVoiceActive(),
                wakeWordEnabled = LaylaWakeService.isRunning,
                floatingAvatarEnabled = LaylaFloatingAvatarService.isShowing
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

    fun testLaylaVoice(previewLocalOnly: Boolean = false) {
        tts.testVoice(previewLocalOnly = previewLocalOnly)
    }

    fun refreshArabicVoices() {
        val voices = tts.listArabicVoices()
        _state.update {
            it.copy(
                availableArabicVoices = voices,
                egyptianTtsReady = tts.isEgyptianVoiceActive(),
                currentVoiceLabel = tts.currentVoiceLabel()
            )
        }
    }

    fun selectLocalVoice(voiceId: String) {
        prefs.selectedVoiceId = voiceId
        tts.applyVoiceById(voiceId)
        LaylaFloatingAvatarService.refreshVoice(appContext)
        _state.update {
            it.copy(
                selectedVoiceId = voiceId,
                egyptianTtsReady = tts.isEgyptianVoiceActive(),
                currentVoiceLabel = tts.currentVoiceLabel()
            )
        }
        tts.testVoice(previewLocalOnly = true)
    }

    fun saveVoiceTutConfig(enabled: Boolean, speaker: String, hfTokenInput: String, customUrl: String) {
        prefs.voiceTutEnabled = enabled
        val cleanSpeaker = speaker.trim().ifBlank { "Hanan" }
        prefs.voiceTutSpeaker = cleanSpeaker
        if (hfTokenInput.isNotBlank()) {
            secretStore.hfToken = hfTokenInput.trim()
        }
        prefs.voiceTutUrl = customUrl.trim()
        tts.configureVoiceTut(enabled, cleanSpeaker, secretStore.hfToken, prefs.voiceTutUrl)
        LaylaFloatingAvatarService.refreshVoice(appContext)
        _state.update {
            it.copy(
                voiceTutEnabled = enabled,
                voiceTutSpeaker = cleanSpeaker,
                hfTokenSet = secretStore.hfToken.isNotBlank(),
                voiceTutUrl = prefs.voiceTutUrl,
                egyptianTtsReady = tts.isEgyptianVoiceActive(),
                currentVoiceLabel = tts.currentVoiceLabel(),
                bannerMessage = if (enabled) "تم تفعيل الصوت المصري ($cleanSpeaker)!" else "وقّفت VoiceTut — هستخدم صوت OpenAI أو الموبايل."
            )
        }
        if (enabled) {
            tts.testVoice(previewLocalOnly = false)
        }
    }

    fun clearHfToken() {
        secretStore.hfToken = ""
        tts.configureVoiceTut(prefs.voiceTutEnabled, prefs.voiceTutSpeaker, "", prefs.voiceTutUrl)
        LaylaFloatingAvatarService.refreshVoice(appContext)
        _state.update { it.copy(hfTokenSet = false, bannerMessage = "مسحت توكن HuggingFace.") }
    }

    fun saveSmartAiKey(apiKeyInput: String) {
        val clean = apiKeyInput.trim()
        if (clean.isBlank()) return
        secretStore.smartAiApiKey = clean
        val provider = freeAi.detectProvider(clean)
        _state.update {
            it.copy(
                smartAiKeySet = true,
                smartAiProviderLabel = provider.labelAr,
                bannerMessage = "تم حفظ مفتاح الذكاء مشفّر على موبايلك (${provider.labelAr})!"
            )
        }
    }

    fun clearSmartAiKey() {
        secretStore.smartAiApiKey = ""
        _state.update {
            it.copy(
                smartAiKeySet = false,
                smartAiProviderLabel = freeAi.detectProvider("").labelAr,
                bannerMessage = "مسحت مفتاح الذكاء — رجعت للوضع المجاني التلقائي."
            )
        }
    }

    fun saveOpenAiVoiceConfig(apiKey: String, voiceName: String) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isNotBlank()) {
            secretStore.openAiApiKey = cleanKey
        }
        val cleanVoice = voiceName.trim().ifBlank { "nova" }
        prefs.openAiVoiceName = cleanVoice
        tts.configureOpenAi(secretStore.openAiApiKey, cleanVoice)
        LaylaFloatingAvatarService.refreshVoice(appContext)
        _state.update {
            it.copy(
                openAiApiKeySet = secretStore.openAiApiKey.isNotBlank(),
                openAiVoiceName = cleanVoice,
                egyptianTtsReady = tts.isEgyptianVoiceActive(),
                currentVoiceLabel = tts.currentVoiceLabel(),
                bannerMessage = if (secretStore.openAiApiKey.isNotBlank()) {
                    "حفظت مفتاح GPT مشفّر على موبايلك بصوت $cleanVoice!"
                } else {
                    "اخترت صوت $cleanVoice — ضيف مفتاح OpenAI عشان يشتغل."
                }
            )
        }
        if (secretStore.openAiApiKey.isNotBlank()) {
            tts.testVoice(previewLocalOnly = false)
        }
    }

    fun clearOpenAiApiKey() {
        secretStore.openAiApiKey = ""
        tts.configureOpenAi("", prefs.openAiVoiceName)
        LaylaFloatingAvatarService.refreshVoice(appContext)
        _state.update {
            it.copy(
                openAiApiKeySet = false,
                egyptianTtsReady = tts.isEgyptianVoiceActive(),
                currentVoiceLabel = tts.currentVoiceLabel(),
                bannerMessage = "مسحت مفتاح GPT — رجعت لصوت الموبايل المحلي."
            )
        }
    }

    fun toggleVoiceprintEnabled(enabled: Boolean) {
        prefs.voiceprintEnabled = enabled
        _state.update {
            it.copy(
                voiceprintEnabled = enabled,
                bannerMessage = if (enabled) "فعّلت حماية بصمة الصوت." else "وقّفت بصمة الصوت مؤقتاً — ليلي هتسمعك علطول."
            )
        }
    }

    fun forgetFact(fact: String) {
        val updated = memoryStore.forgetFact(fact)
        _state.update { it.copy(learnedFacts = updated) }
    }

    fun clearFriendMemory() {
        memoryStore.clearAll()
        _state.update {
            it.copy(
                userName = "",
                learnedFacts = emptyList(),
                bannerMessage = "مسحت ذاكرتي الشخصية عنك — نبدأ من الأول!"
            )
        }
    }

    fun selectVoicePreset(preset: VoiceStylePreset) {
        prefs.voiceStylePresetName = preset.name
        tts.applyPreset(preset)
        LaylaFloatingAvatarService.refreshVoice(appContext)
        _state.update { it.copy(voiceStylePreset = preset) }
        tts.speak("تمام، ده أسلوبي الجديد بنبرة ${preset.labelAr}.")
    }

    fun addShortcut(trigger: String, command: String) {
        val updated = shortcutsStore.add(trigger, command)
        _state.update { it.copy(shortcuts = updated, bannerMessage = "حفظتلك المهارة «$trigger»!") }
    }

    fun removeShortcut(id: String) {
        val updated = shortcutsStore.remove(id)
        _state.update { it.copy(shortcuts = updated) }
    }

    fun openReadTextDialog() {
        autoLoopJob?.cancel()
        _state.update { it.copy(showReadTextDialog = true) }
    }

    fun closeReadTextDialog() {
        _state.update { it.copy(showReadTextDialog = false) }
        scheduleNextHandsFreeListen(delayMs = 500L)
    }

    fun speakArbitraryText(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        lastSpokenReply = clean
        appendBubble(false, clean)
        tts.speak(clean, verbatim = true)
        _state.update { it.copy(statusText = clean) }
    }

    fun stopSpeakingOnly() {
        tts.stop()
    }

    fun clearChatMemory() {
        freeAi.clearMemory()
        _state.update {
            it.copy(
                chatMessages = listOf(ChatBubble("reset_${System.currentTimeMillis()}", false, "تمام، بدأنا صفحة جديدة! عايز نتكلم في إيه؟")),
                bannerMessage = "فضّيت ذاكرة الكلام وبدأنا من الأول."
            )
        }
    }

    fun acceptCloudConsent() {
        prefs.cloudConsentAccepted = true
        _state.update { it.copy(consentAccepted = true, showConsentDialog = false) }
    }

    fun dismissConsentDialog() {
        _state.update { it.copy(showConsentDialog = false) }
    }

    private fun requestCloudConsentIfNeeded(): Boolean {
        if (prefs.localMode || !networkMonitor.checkCurrentlyOnline()) return true
        if (!prefs.cloudConsentAccepted) {
            _state.update { it.copy(showConsentDialog = true) }
            return false
        }
        return true
    }

    fun toggleFloatingAvatar(enabled: Boolean) {
        if (enabled) {
            if (!Settings.canDrawOverlays(appContext)) {
                showBanner("فعّل صلاحية «الظهور فوق التطبيقات» الأول عشان أفاتار ليلي يطلع على الشاشة.")
                return
            }
            prefs.floatingAvatarEnabled = true
            runCatching { LaylaFloatingAvatarService.start(appContext) }
            _state.update { it.copy(floatingAvatarEnabled = true) }
            showBanner("ظهرتلك ليلي كأفاتار صغير أسفل الشاشة — اسحبيه في أي مكان!")
        } else {
            prefs.floatingAvatarEnabled = false
            runCatching { LaylaFloatingAvatarService.stop(appContext) }
            _state.update { it.copy(floatingAvatarEnabled = false) }
            showBanner("خفيت الأفاتار العائم.")
        }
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
                    showBanner("خلصانة! ليلي شغّالة في الخلفية — قول «يا ليلي» في أي وقت.")
                }
                .onFailure {
                    prefs.wakeWordEnabled = false
                    _state.update { it.copy(wakeWordEnabled = false) }
                    showBanner("معرفتش أشغّل خدمة الخلفية، فعّل صلاحية الإشعارات وجرب تاني.")
                }
        } else {
            prefs.wakeWordEnabled = false
            runCatching { LaylaWakeService.stop(appContext) }
            _state.update { it.copy(wakeWordEnabled = false) }
            showBanner("تمام، وقّفت الاستماع في الخلفية.")
        }
    }

    fun toggleHandsFree(enabled: Boolean) {
        prefs.handsFreeEnabled = enabled
        consecutiveTimeouts = 0
        _state.update { it.copy(handsFreeEnabled = enabled, handsFreePaused = !enabled) }
        if (enabled) {
            scheduleNextHandsFreeListen(delayMs = 300L)
            showBanner("تمام! الاستماع التلقائي شغّال — مش محتاج تدوس زرار المايك.")
        } else {
            autoLoopJob?.cancel()
            showBanner("وقّفت الاستماع التلقائي.")
        }
    }

    fun startVoiceCommand() {
        if (!requestCloudConsentIfNeeded()) return
        if (_state.value.isListening || _state.value.isProcessing) return

        LaylaWakeService.pausedForActiveSession = true
        val online = networkMonitor.checkCurrentlyOnline()
        if (prefs.localMode || !online) {
            startStandaloneVoiceCommand(online)
        } else {
            startCloudVoiceCommand()
        }
    }

    private fun startStandaloneVoiceCommand(online: Boolean) {
        val profile = if (prefs.voiceprintEnabled) cachedProfile else null
        if (profile == null) {
            listenWithOnDeviceSpeech(voiceConfidence = null, preferOffline = !online)
            return
        }

        activeJob = viewModelScope.launch {
            try {
                _state.update {
                    it.copy(
                        isListening = true,
                        statusText = "قولي أي كلمة قصيرة أتأكد إنه صوتك",
                        audioLevel = 0f,
                        bannerMessage = null
                    )
                }
                val pcm = recorder.recordForMillis(durationMs = 2600L, autoStopOnSilence = true) { level ->
                    _state.update { it.copy(audioLevel = level) }
                }
                _state.update {
                    it.copy(
                        isListening = false,
                        isProcessing = true,
                        audioLevel = 0f,
                        statusText = "ثواني بطابق بصمة صوتك..."
                    )
                }

                val hasSpeech = withContext(Dispatchers.Default) { VoiceActivityDetector.hasSpeech(pcm) }
                if (!hasSpeech) {
                    consecutiveTimeouts++
                    finishWithStatus("مسمعتش صوت واضح، جرب تاني.")
                    scheduleNextHandsFreeListen(delayMs = 700L)
                    return@launch
                }

                val verification = withContext(Dispatchers.Default) {
                    verifier.verify(pcm, profile, threshold = prefs.voiceThreshold)
                }
                _state.update { it.copy(lastVoiceScore = verification.score) }
                if (!verification.verified) {
                    rejectVoiceprint(verification.score)
                    return@launch
                }

                consecutiveTimeouts = 0
                _state.update { it.copy(isProcessing = false) }
                listenWithOnDeviceSpeech(voiceConfidence = verification.score, preferOffline = !online)
            } catch (_: CancellationException) {
                finishWithStatus("وقفت فوراً.")
            }
        }
    }

    private fun listenWithOnDeviceSpeech(voiceConfidence: Float?, preferOffline: Boolean) {
        _state.update {
            it.copy(
                isListening = true,
                isProcessing = false,
                audioLevel = 0f,
                statusText = when {
                    voiceConfidence != null -> "تمام ده صوتك! قولي عايز إيه يا صاحبي"
                    preferOffline -> "أوفلاين وسامعاك — اتكلم علطول"
                    else -> "سامعاك — اتكلم علطول"
                }
            )
        }
        speechHelper.startListening(
            preferOffline = preferOffline,
            onLevel = { level -> _state.update { it.copy(audioLevel = level) } },
            onResult = { transcript ->
                consecutiveTimeouts = 0
                _state.update { it.copy(isListening = false, isProcessing = true, audioLevel = 0f) }
                appendBubble(true, transcript)
                processSmartHybrid(transcript, voiceConfidence)
            },
            onError = { errorMsg ->
                consecutiveTimeouts++
                finishWithStatus(errorMsg)
                scheduleNextHandsFreeListen(delayMs = 800L)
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
                    consecutiveTimeouts++
                    finishWithStatus("مسمعتش صوت واضح، جرب تاني.")
                    scheduleNextHandsFreeListen(delayMs = 800L)
                    return@launch
                }

                var confidence: Float? = null
                val profile = if (prefs.voiceprintEnabled) cachedProfile else null
                if (profile != null) {
                    val verification = withContext(Dispatchers.Default) {
                        verifier.verify(pcm, profile, threshold = prefs.voiceThreshold)
                    }
                    confidence = verification.score
                    _state.update { it.copy(lastVoiceScore = verification.score) }
                    if (!verification.verified) {
                        rejectVoiceprint(verification.score)
                        return@launch
                    }
                }

                consecutiveTimeouts = 0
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
        val msg = "مش عارفة الصوت ده ($pct%). مش هنفّذ غير لصاحب الموبايل."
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
        appendBubble(false, msg)
        if (prefs.ttsEnabled) tts.speak("معلش، ده مش صوت صاحب الموبايل.") else LaylaWakeService.pausedForActiveSession = false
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
        val clean = text.trim()
        if (clean.isBlank()) return
        if (!requestCloudConsentIfNeeded()) return
        if (_state.value.isProcessing) return

        consecutiveTimeouts = 0
        appendBubble(true, clean)
        val online = networkMonitor.checkCurrentlyOnline()
        if (prefs.localMode || !online) {
            processSmartHybrid(clean, voiceConfidence = null)
        } else {
            activeJob = viewModelScope.launch {
                try {
                    _state.update { it.copy(isProcessing = true, statusText = "ثواني بفهم طلبك...", bannerMessage = null) }
                    val result = api.sendTextCommand(
                        baseUrl = prefs.backendUrl,
                        text = clean,
                        context = currentDeviceContext(),
                        authToken = prefs.devAuthToken
                    )
                    if (result.isSuccess) {
                        handleBackendResult(result, voiceConfidence = null)
                    } else {
                        processSmartHybrid(clean, voiceConfidence = null)
                    }
                } catch (_: CancellationException) {
                    finishWithStatus("وقفت فوراً.")
                }
            }
        }
    }

    private fun processSmartHybrid(text: String, voiceConfidence: Float?) {
        activeJob = viewModelScope.launch {
            try {
                val lower = text.trim().lowercase()

                // Smart replay / undo / memory commands
                if (lower in setOf("عيد", "قولي تاني", "اقريها تاني", "عيدي الكلام", "تاني") && lastSpokenReply.isNotBlank()) {
                    _state.update { it.copy(isProcessing = false, statusText = lastSpokenReply) }
                    appendBubble(false, lastSpokenReply)
                    if (prefs.ttsEnabled) tts.speak(lastSpokenReply)
                    return@launch
                }
                if (listOf("امسح الكلام", "ابدأ من الأول", "انسى اللي فات").any { it in lower }) {
                    _state.update { it.copy(isProcessing = false) }
                    clearChatMemory()
                    if (prefs.ttsEnabled) tts.speak("خلصانة، بدأت معاك من الأول.")
                    return@launch
                }
                if (lower in setOf("نكتة تانية", "واحدة تانية", "اللي بعده")) {
                    val jokeResp = LocalCommandParser.parse("قولي نكتة")
                    handleBackendResult(Result.success(jokeResp), voiceConfidence)
                    return@launch
                }

                // Voice learning & friendship memory commands (runs offline or online!)
                val learningReply = LaylaLearningHandler.tryHandle(text, memoryStore, shortcutsStore)
                if (learningReply != null) {
                    _state.update {
                        it.copy(
                            isProcessing = false,
                            userName = memoryStore.userName,
                            learnedFacts = memoryStore.loadFacts(),
                            shortcuts = shortcutsStore.loadAll(),
                            statusText = learningReply
                        )
                    }
                    lastSpokenReply = learningReply
                    appendBubble(false, learningReply)
                    if (prefs.ttsEnabled) tts.speak(learningReply) else {
                        LaylaWakeService.pausedForActiveSession = false
                        scheduleNextHandsFreeListen(delayMs = 550L)
                    }
                    return@launch
                }

                // Expand custom user-taught Egyptian shortcut if matched
                val expanded = shortcutsStore.match(text) ?: text

                _state.update { it.copy(isProcessing = true, statusText = "ثواني بفكرلك...", bannerMessage = null) }
                val parsed = LocalCommandParser.parseChained(expanded)
                if (LocalCommandParser.isUnmatchedFallback(parsed) && prefs.freeAiEnabled) {
                    _state.update { it.copy(statusText = "ثواني...") }
                    val outcome = freeAi.understandAndActDetailed(
                        userMessage = parsed.transcript,
                        friendContext = memoryStore.buildFriendContext(),
                        smartAiKey = secretStore.smartAiApiKey,
                        openAiFallbackKey = secretStore.openAiApiKey
                    )
                    if (outcome.response != null) {
                        networkMonitor.markOnline(true)
                        handleBackendResult(Result.success(outcome.response), voiceConfidence)
                        return@launch
                    } else if (outcome.isRealNetworkFailure && !networkMonitor.checkCurrentlyOnline()) {
                        networkMonitor.markOnline(false)
                    } else {
                        networkMonitor.markOnline(true)
                        val busyResp = parsed.copy(
                            replyAr = "السيرفر المجاني عليه ضغط لحظي — قولّي أمر مباشر أو ضيف مفتاح Groq مجاني من الإعدادات عشان أرد بطلاقة دايماً."
                        )
                        handleBackendResult(Result.success(busyResp), voiceConfidence)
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
            finishWithStatus("مش عارفة أوصل للسيرفر (${ex.localizedMessage ?: "مشكلة نت"}). خلّيني على الوضع الذكي التلقائي.")
            return
        }

        if (response.safetyFlags.blocked) {
            lastSpokenReply = response.replyAr
            appendBubble(false, response.replyAr)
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
            lastSpokenReply = response.replyAr
            appendBubble(false, response.replyAr)
            recordHistory(response, emptyList(), "reply_only", voiceConfidence)
            if (prefs.ttsEnabled) tts.speak(response.replyAr) else {
                LaylaWakeService.pausedForActiveSession = false
                scheduleNextHandsFreeListen(delayMs = 550L)
            }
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
            lastSpokenReply = response.replyAr
            appendBubble(false, "${response.replyAr} — مستنية تأكيدك.")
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
        appendBubble(false, "تمام، لغيت الأمر.")
        LaylaWakeService.pausedForActiveSession = false
        _state.update {
            it.copy(
                pendingConfirmation = null,
                statusText = "تمام، لغيت الأمر.",
                history = prefs.loadHistory()
            )
        }
        scheduleNextHandsFreeListen(delayMs = 550L)
    }

    private fun executeApproved(
        response: CommandResponse,
        decision: PolicyDecision,
        voiceConfidence: Float?
    ) {
        val results = executor.executeAll(decision.allowedActions)
        val isVerbatimRead = decision.allowedActions.any { it.tool == "tts.speak_text" }
        val summaries = results.map { "${if (it.success) "✓" else "✗"} ${it.messageAr}" }
        val status = if (results.all { it.success }) "executed" else "partial_error"
        val spokenText = results.joinToString("، ") { it.messageAr }.ifBlank { response.replyAr }
        lastSpokenReply = spokenText
        appendBubble(false, spokenText)
        recordHistory(response, summaries, status, voiceConfidence)
        if (prefs.ttsEnabled || isVerbatimRead) tts.speak(spokenText, verbatim = isVerbatimRead) else {
            LaylaWakeService.pausedForActiveSession = false
            scheduleNextHandsFreeListen(delayMs = 600L)
        }
        _state.update {
            it.copy(
                isProcessing = false,
                lastResponse = response,
                statusText = spokenText,
                bannerMessage = if (isVerbatimRead) "ليلي بتقرالك الجملة بصوتها" else summaries.joinToString(" • "),
                history = prefs.loadHistory()
            )
        }
    }

    fun emergencyStop() {
        activeJob?.cancel()
        activeJob = null
        autoLoopJob?.cancel()
        speechHelper.stop()
        tts.stop()
        LaylaWakeService.pausedForActiveSession = false
        _state.update {
            it.copy(
                isListening = false,
                isProcessing = false,
                isSpeaking = false,
                handsFreePaused = true,
                audioLevel = 0f,
                pendingConfirmation = null,
                statusText = "وقّفت كل حاجة — دوس على ليلي عشان تكمل."
            )
        }
    }

    fun recordEnrollmentSample() {
        if (_state.value.isListening) return
        autoLoopJob?.cancel()
        LaylaWakeService.pausedForActiveSession = true
        activeJob = viewModelScope.launch {
            try {
                _state.update {
                    it.copy(
                        isListening = true,
                        voiceTestResult = null,
                        enrollmentStatus = "بسجّل صوتك... اتكلم بطبيعتك ومن غير دوشة"
                    )
                }
                val pcm = recorder.recordForMillis(durationMs = 3600L, autoStopOnSilence = true) { level ->
                    _state.update { it.copy(audioLevel = level) }
                }
                val hasSpeech = withContext(Dispatchers.Default) { VoiceActivityDetector.hasSpeech(pcm) }
                if (!hasSpeech) {
                    LaylaWakeService.pausedForActiveSession = false
                    _state.update {
                        it.copy(
                            isListening = false,
                            audioLevel = 0f,
                            enrollmentStatus = "مسمعتش صوت واضح، قرّب من المايك وجرب تاني."
                        )
                    }
                    return@launch
                }

                val prev = _state.value.enrollmentSamples
                if (prev.isNotEmpty()) {
                    val consistency = withContext(Dispatchers.Default) {
                        verifier.checkSampleConsistency(pcm, prev)
                    }
                    if (consistency < 0.42f) {
                        LaylaWakeService.pausedForActiveSession = false
                        _state.update {
                            it.copy(
                                isListening = false,
                                audioLevel = 0f,
                                enrollmentStatus = "العينة دي مختلفة أوي عن اللي قبلها (${(consistency * 100).toInt()}%) — جرب تاني في هدوء."
                            )
                        }
                        return@launch
                    }
                }

                val updated = prev + listOf(pcm)
                if (updated.size >= 3) {
                    val profile = withContext(Dispatchers.Default) { verifier.createProfile(updated) }
                    voiceStore.saveProfile(profile)
                    prefs.voiceThreshold = profile.calibratedThreshold
                    cachedProfile = profile
                    LaylaWakeService.pausedForActiveSession = false
                    val calPct = (profile.calibratedThreshold * 100).toInt()
                    _state.update {
                        it.copy(
                            isListening = false,
                            audioLevel = 0f,
                            enrollmentSamples = emptyList(),
                            voiceEnrolled = true,
                            voiceprintNeedsUpgrade = false,
                            calibratedThreshold = profile.calibratedThreshold,
                            voiceThreshold = profile.calibratedThreshold,
                            enrolledSamplesCount = profile.templates.size,
                            enrollmentStatus = "خلصانة! حفظت بصمتك (${profile.templates.size} قوالب) وظبّطت الحد التلقائي على $calPct% عشان مرفضش صوتك."
                        )
                    }
                } else {
                    LaylaWakeService.pausedForActiveSession = false
                    _state.update {
                        it.copy(
                            isListening = false,
                            audioLevel = 0f,
                            enrollmentSamples = updated,
                            enrollmentStatus = "عاش! سجّلت ${updated.size} من ٣ — سجّل الجملة اللي بعدها."
                        )
                    }
                }
            } catch (_: CancellationException) {
                LaylaWakeService.pausedForActiveSession = false
                _state.update { it.copy(isListening = false, audioLevel = 0f, enrollmentStatus = "لغيت التسجيل.") }
            }
        }
    }

    fun testVoiceprintLive() {
        val profile = cachedProfile ?: run {
            showBanner("سجّل بصمة صوتك الأول عشان تختبرها!")
            return
        }
        if (_state.value.isListening) return
        autoLoopJob?.cancel()
        LaylaWakeService.pausedForActiveSession = true
        activeJob = viewModelScope.launch {
            try {
                _state.update {
                    it.copy(
                        isListening = true,
                        voiceTestResult = "اتكلم أي جملة دلوقتي عشان أختبر صوتك..."
                    )
                }
                val pcm = recorder.recordForMillis(durationMs = 3000L, autoStopOnSilence = true) { level ->
                    _state.update { it.copy(audioLevel = level) }
                }
                val hasSpeech = withContext(Dispatchers.Default) { VoiceActivityDetector.hasSpeech(pcm) }
                LaylaWakeService.pausedForActiveSession = false
                if (!hasSpeech) {
                    _state.update { it.copy(isListening = false, audioLevel = 0f, voiceTestResult = "مسمعتش صوت واضح، جرب تاني.") }
                    return@launch
                }
                val res = withContext(Dispatchers.Default) {
                    verifier.verify(pcm, profile, threshold = prefs.voiceThreshold)
                }
                val pct = (res.score * 100).toInt()
                val cPct = (res.centroidScore * 100).toInt()
                val tPct = (res.bestTemplateScore * 100).toInt()
                val verdict = if (res.verified) "✓ متطابق! ده صوتك يا صاحبي" else "✗ مش متطابق (الحد ${(res.threshold * 100).toInt()}%)"
                _state.update {
                    it.copy(
                        isListening = false,
                        audioLevel = 0f,
                        lastVoiceScore = res.score,
                        voiceTestResult = "$verdict\nالنتيجة الكلية: $pct% (المتوسط: $cPct% • أقرب عينة: $tPct%)"
                    )
                }
            } catch (_: CancellationException) {
                LaylaWakeService.pausedForActiveSession = false
                _state.update { it.copy(isListening = false, audioLevel = 0f, voiceTestResult = "لغيت الاختبار.") }
            }
        }
    }

    fun clearVoiceprint() {
        voiceStore.clearVoiceprint()
        cachedProfile = null
        _state.update {
            it.copy(
                voiceEnrolled = false,
                voiceprintNeedsUpgrade = false,
                calibratedThreshold = null,
                enrolledSamplesCount = 0,
                enrollmentSamples = emptyList(),
                voiceTestResult = null,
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
                bannerMessage = if (localMode) "حفظت الإعدادات — أونلاين/أوفلاين تلقائي!" else "حفظت الإعدادات — متوصلة بسيرفرك الخاص."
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
            val res = if (prefs.localMode || !networkMonitor.checkCurrentlyOnline()) null else api.submitReport(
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
            val remoteResult = if (wasLocal || !networkMonitor.checkCurrentlyOnline()) null else api.requestAccountDeletion(currentUrl, userId, "in_app_request", prefs.devAuthToken)
            runCatching { LaylaWakeService.stop(appContext) }
            runCatching { LaylaFloatingAvatarService.stop(appContext) }
            voiceStore.clearVoiceprint()
            shortcutsStore.clearAll()
            memoryStore.clearAll()
            secretStore.clearAll()
            tts.configureOpenAi("", "nova")
            tts.configureVoiceTut(true, "Hanan", "", "")
            cachedProfile = null
            freeAi.clearMemory()
            prefs.clearAll()
            val message = when {
                wasLocal -> "مسحت بصمة صوتك والسجل والاختصارات وكل بياناتك."
                remoteResult?.isSuccess == true -> "مسحت كل بياناتك وطلب الحذف اتسجل (تذكرة: ${remoteResult.getOrNull()?.ticketId})."
                else -> "مسحت البيانات المحلية وبصمة الصوت. معرفتش أوصل للسيرفر دلوقتي."
            }
            _state.update {
                MainUiState(
                    isOnline = networkMonitor.checkCurrentlyOnline(),
                    shortcuts = shortcutsStore.loadAll(),
                    bannerMessage = message
                )
            }
            refreshPermissions()
        }
    }

    private fun appendBubble(fromUser: Boolean, text: String) {
        _state.update {
            val next = (it.chatMessages + ChatBubble("m_${System.nanoTime()}", fromUser, text)).takeLast(40)
            it.copy(chatMessages = next)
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
        autoLoopJob?.cancel()
        networkMonitor.unregister()
        speechHelper.stop()
        tts.shutdown()
    }
}
